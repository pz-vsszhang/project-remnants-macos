package npcfw.omni.creator;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import npcfw.omni.RemoteWorldAccess;
import npcfw.omni.WorldInventory;
import org.json.JSONArray;
import org.json.JSONObject;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.KahluaTableIterator;
import zombie.GameTime;
import zombie.MapCollisionData;
import zombie.Lua.LuaEventManager;
import zombie.Lua.LuaManager;
import zombie.characters.IsoPlayer;
import zombie.characters.action.ActionGroup;
import zombie.characters.animals.AnimalPopulationManager;
import zombie.characters.animals.IsoAnimal;
import zombie.globalObjects.SGlobalObjectSystem;
import zombie.globalObjects.SGlobalObjects;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Food;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.inventory.types.WeaponPart;
import zombie.iso.ChunkSaveWorker;
import zombie.iso.IsoCell;
import zombie.iso.IsoChunk;
import zombie.iso.IsoFloorBloodSplat;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.LosUtil;
import zombie.iso.areas.DesignationZone;
import zombie.iso.areas.DesignationZoneAnimal;
import zombie.iso.areas.isoregion.IsoRegions;
import zombie.iso.objects.IsoBarbecue;
import zombie.iso.objects.IsoCarBatteryCharger;
import zombie.iso.objects.IsoClothingDryer;
import zombie.iso.objects.IsoClothingWasher;
import zombie.iso.objects.IsoCombinationWasherDryer;
import zombie.iso.objects.IsoCompost;
import zombie.iso.objects.IsoDeadBody;
import zombie.iso.objects.IsoFireplace;
import zombie.iso.objects.IsoGenerator;
import zombie.iso.objects.IsoHutch;
import zombie.iso.objects.IsoStackedWasherDryer;
import zombie.iso.objects.IsoStove;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.iso.objects.IsoHutch.NestBox;
import zombie.iso.sprite.IsoSpriteGrid;
import zombie.popman.animal.AnimalInstanceManager;
import zombie.vehicles.BaseVehicle;
import zombie.vehicles.VehiclePart;
import zombie.vehicles.VehiclesDB2;

public final class OmniWorldSnapshot {
   public final JSONObject identities;
   private final Set<Object> adjusted = Collections.newSetFromMap(new IdentityHashMap<>());
   private final double delta;
   private final long calendarDelta;
   private final int version;
   private final double farmingDelta;
   private final Set<Integer> allocated = new HashSet<>();
   private String inventoryNamespace = "";

   public double hoursDelta() {
      return this.delta;
   }

   public void adjustNpcInventory(ItemContainer var1, String var2) {
      this.adjusted.clear();
      this.inventoryNamespace = var2 + "/";

      try {
         this.adjustContainer(var1);
      } finally {
         this.inventoryNamespace = "";
         this.adjusted.clear();
      }
   }

   public OmniWorldSnapshot(JSONObject var1, double var2, long var4, double var6, int var8) {
      this.identities = var1;
      this.delta = GameTime.getInstance().getWorldAgeHours() - var2;
      this.calendarDelta = GameTime.getInstance().getCalender().getTimeInMillis() - var4;
      this.version = var8;
      this.farmingDelta = farmingHours() - var6;

      for (String var10 : var1.keySet()) {
         this.allocated.add(var1.getInt(var10));
      }
   }

   public static double farmingHours() {
      SGlobalObjectSystem var0 = SGlobalObjects.getSystemByName("farming");
      Object var1 = var0 == null ? null : var0.getModData().rawget("hoursElapsed");
      return var1 instanceof Number ? ((Number)var1).doubleValue() : 0.0;
   }

   public static String bytes(WorldInventory.Encoder var0) throws IOException {
      return Base64.getEncoder().encodeToString(WorldInventory.encode(var0));
   }

   public static ByteBuffer buffer(String var0) {
      return ByteBuffer.wrap(Base64.getDecoder().decode(var0));
   }

   static <T> List<T> snapshot(List<T> var0) {
      ArrayList var1 = new ArrayList(var0.size());

      for (int var2 = 0; var2 < var0.size(); var2++) {
         var1.add(var0.get(var2));
      }

      return var1;
   }

   public static List<int[]> chunks(JSONArray var0) {
      TreeMap var1 = new TreeMap();
      byte var2 = 8;

      for (Object var4 : var0) {
         JSONArray var5 = (JSONArray)var4;
         OmniProject.bounds(var5);

         for (int var6 = Math.floorDiv(var5.getInt(1), var2); var6 <= Math.floorDiv(var5.getInt(4), var2); var6++) {
            for (int var7 = Math.floorDiv(var5.getInt(0), var2); var7 <= Math.floorDiv(var5.getInt(3), var2); var7++) {
               var1.put(var7 + "," + var6, new int[]{var7, var6});
            }
         }
      }

      return new ArrayList<>(var1.values());
   }

   public static JSONObject capture(int var0, int var1, JSONArray var2) throws IOException {
      IsoChunk var3 = IsoWorld.instance.currentCell.getChunk(var0, var1);
      if (var3 != null && var3.loaded) {
         JSONArray var4 = new JSONArray();
         JSONArray var5 = new JSONArray();
         JSONArray var6 = new JSONArray();
         Set var7 = Collections.newSetFromMap(new IdentityHashMap());
         byte var8 = 8;

         for (int var9 = -32; var9 <= 31; var9++) {
            for (int var10 = var1 * var8; var10 < (var1 + 1) * var8; var10++) {
               for (int var11 = var0 * var8; var11 < (var0 + 1) * var8; var11++) {
                  if (OmniProject.contains(var2, var11, var10, var9)) {
                     IsoGridSquare var12 = var3.getGridSquare(Math.floorMod(var11, var8), Math.floorMod(var10, var8), var9);
                     JSONObject var13 = new JSONObject().put("x", var11).put("y", var10).put("z", var9);
                     if (var12 != null) {
                        if (var12.isUserDefinedRoom()) {
                           throw new IOException("CUSTOM_ROOM_DEFINITION_UNSUPPORTED: " + var11 + "," + var10 + "," + var9);
                        }

                        for (int var14 = 0; var14 < var12.getObjects().size(); var14++) {
                           IsoObject var15 = var12.getObjects().get(var14);
                           synchronizeGlobalObject(var15);
                           if (!var15.Serialize()) {
                              throw new IOException("UNSERIALIZABLE_OBJECT: " + var15.getClass().getName() + " at " + var11 + "," + var10 + "," + var9);
                           }

                           if (!var15.getClass().getName().startsWith("zombie.")) {
                              throw new IOException("UNSUPPORTED_OBJECT: " + var15.getClass().getName());
                           }

                           validateFootprint(var15, var2);
                           if (var15 instanceof IsoHutch) {
                              IsoHutch var16 = (IsoHutch)var15;
                              var7.addAll(var16.animalInside.values());

                              for (int var17 = 0; var17 <= var16.getMaxNestBox(); var17++) {
                                 if (var16.getAnimalInNestBox(var17) != null) {
                                    var7.add(var16.getAnimalInNestBox(var17));
                                 }
                              }
                           }
                        }

                        for (IsoMovingObject var34 : var12.getStaticMovingObjects()) {
                           if (!(var34 instanceof IsoDeadBody)) {
                              throw new IOException("UNSUPPORTED_STATIC_OBJECT: " + var34.getClass().getName());
                           }
                        }

                        var13.put("contents", contents(var12));
                        var13.put("data", bytes(var1x -> var12.save(var1x, null, false)))
                           .put("objects", var12.getObjects().size())
                           .put("bodies", var12.getStaticMovingObjects().size())
                           .put("room", var12.getRoomID())
                           .put("trap", new JSONArray(new int[]{var12.getTrapPositionX(), var12.getTrapPositionY(), var12.getTrapPositionZ()}));
                        JSONArray var33 = new JSONArray();

                        for (int var35 = 0; var35 < var12.getObjects().size(); var35++) {
                           var33.put(extra(var12.getObjects().get(var35)));
                        }

                        var13.put("extras", var33);
                     }

                     var4.put(var13);
                  }
               }
            }
         }

         for (BaseVehicle var21 : new ArrayList<>(var3.vehicles)) {
            if (OmniProject.contains(var2, var21.getX(), var21.getY(), var21.getZ())) {
               for (int var25 = (int)var21.getY() - 16; var25 <= (int)var21.getY() + 16; var25++) {
                  for (int var29 = (int)var21.getX() - 16; var29 <= (int)var21.getX() + 16; var29++) {
                     IsoGridSquare var31 = IsoWorld.instance.currentCell.getGridSquare(var29, var25, (int)var21.getZ());
                     if (var31 != null && var21.isIntersectingSquare(var31) && !OmniProject.contains(var2, var29, var25, var21.getZ())) {
                        throw new IOException("VEHICLE_CROSSES_CLAIM: " + var21.getScriptName());
                     }
                  }
               }

               BaseVehicle var26 = var21.getTowingPartner();
               if (var26 != null && !OmniProject.contains(var2, var26.getX(), var26.getY(), var26.getZ())) {
                  throw new IOException("TRAILER_OUTSIDE_CLAIM");
               }

               if (var21.animals != null) {
                  var7.addAll(var21.animals);
               }

               JSONObject var30 = new JSONObject()
                  .put("data", bytes(var1x -> var21.save(var1x, false)))
                  .put("id", var21.sqlId)
                  .put("x", var21.getX())
                  .put("y", var21.getY())
                  .put("z", var21.getZ())
                  .put("contents", vehicleContents(var21));
               if (var21.getVehicleTowing() != null) {
                  var30.put("towing", var21.getVehicleTowing().sqlId)
                     .put("selfAttachment", var21.getTowAttachmentSelf())
                     .put("otherAttachment", var21.getTowAttachmentOther());
               }

               var5.put(var30);
            }
         }

         for (IsoMovingObject var22 : new ArrayList<>(IsoWorld.instance.currentCell.getObjectList())) {
            if (var22 instanceof IsoAnimal) {
               IsoAnimal var27 = (IsoAnimal)var22;
               if (!var7.contains(var27)
                  && Math.floorDiv(var27.getXi(), var8) == var0
                  && Math.floorDiv(var27.getYi(), var8) == var1
                  && OmniProject.contains(var2, var27.getX(), var27.getY(), var27.getZ())) {
                  if (var27.mother != null && !OmniProject.contains(var2, var27.mother.getX(), var27.mother.getY(), var27.mother.getZ())) {
                     throw new IOException("ANIMAL_PARENT_OUTSIDE_CLAIM");
                  }

                  var6.put(
                     new JSONObject()
                        .put("data", bytes(var1x -> var27.save(var1x, false)))
                        .put("id", var27.getAnimalID())
                        .put("x", var27.getX())
                        .put("y", var27.getY())
                        .put("z", var27.getZ())
                  );
               }
            }
         }

         JSONArray var20 = new JSONArray();

         for (int var23 = 0; var23 < var3.floorBloodSplats.size(); var23++) {
            captureBlood(var3.floorBloodSplats.get(var23), var0, var1, var2, var20, false);
         }

         for (IsoFloorBloodSplat var28 : var3.floorBloodSplatsFade) {
            captureBlood(var28, var0, var1, var2, var20, true);
         }

         return new JSONObject()
            .put("cx", var0)
            .put("cy", var1)
            .put("tiles", var4)
            .put("vehicles", var5)
            .put("animals", var6)
            .put("blood", var20)
            .put("embeddedAnimals", var7.size());
      } else {
         throw new IOException("CHUNK_NOT_LOADED: " + var0 + "," + var1);
      }
   }

   private static void captureBlood(IsoFloorBloodSplat var0, int var1, int var2, JSONArray var3, JSONArray var4, boolean var5) {
      if (OmniProject.contains(var3, var1 * 8 + var0.x, var2 * 8 + var0.y, var0.z)) {
         var4.put(
            new JSONObject()
               .put("x", var0.x)
               .put("y", var0.y)
               .put("z", var0.z)
               .put("type", var0.type)
               .put("hours", var0.worldAge)
               .put("index", var0.index)
               .put("fade", var0.fade)
               .put("fading", var5)
         );
      }
   }

   private static Object field(Object var0, String var1) {
      try {
         Field var2 = var0.getClass().getDeclaredField(var1);
         var2.setAccessible(true);
         return var2.get(var0);
      } catch (ReflectiveOperationException var3) {
         throw new IllegalStateException("Cannot record " + var0.getClass().getName() + "." + var1, var3);
      }
   }

   private static JSONObject fields(Object var0, String... var1) {
      JSONObject var2 = new JSONObject();

      for (String var6 : var1) {
         var2.put(var6, field(var0, var6));
      }

      return var2;
   }

   private static JSONObject extra(IsoObject var0) throws IOException {
      JSONObject var1 = new JSONObject();
      if (var0 instanceof IsoClothingWasher || var0 instanceof IsoClothingDryer) {
         var1.put("logic", fields(field(var0, "logic"), "lastUpdate", "startTime", "cycleFinished", "alreadyExecuted"));
      }

      if (var0 instanceof IsoStackedWasherDryer || var0 instanceof IsoCombinationWasherDryer) {
         var1.put("washer", fields(field(var0, "washer"), "lastUpdate", "startTime", "cycleFinished", "alreadyExecuted"));
         var1.put("dryer", fields(field(var0, "dryer"), "lastUpdate", "startTime", "cycleFinished", "alreadyExecuted"));
      }

      if (var0 instanceof IsoStove) {
         var1.put("stove", fields(var0, "startTime", "stopTime", "currentTemperature"));
      }

      if (var0 instanceof IsoHutch) {
         JSONObject var2 = new JSONObject();

         for (Entry var4 : ((IsoHutch)var0).deadBodiesInside.entrySet()) {
            var2.put(((Integer)var4.getKey()).toString(), bytes(var1x -> ((IsoDeadBody)var4.getValue()).save(var1x, false)));
         }

         var1.put("hutchBodies", var2);
      }

      return var1;
   }

   private void restoreFields(Object var1, JSONObject var2) throws IOException {
      for (String var4 : var2.keySet()) {
         try {
            Field var5 = var1.getClass().getDeclaredField(var4);
            var5.setAccessible(true);
            Object var6 = var2.get(var4);
            if (!(var6 instanceof Number)) {
               var5.set(var1, var6);
            } else {
               double var7 = ((Number)var6).doubleValue();
               if (var4.equals("lastUpdate") && var7 >= 0.0 || (var4.equals("startTime") || var4.equals("stopTime")) && var7 > 0.0) {
                  var7 += this.delta;
               }

               if (var5.getType() == float.class) {
                  var5.setFloat(var1, (float)var7);
               } else {
                  if (var5.getType() != double.class) {
                     throw new IOException("Unsupported supplement field");
                  }

                  var5.setDouble(var1, var7);
               }
            }
         } catch (ReflectiveOperationException var9) {
            throw new IOException("Cannot restore object state", var9);
         }
      }
   }

   private void restoreExtra(IsoObject var1, JSONObject var2) throws IOException {
      for (String var6 : new String[]{"logic", "washer", "dryer"}) {
         if (var2.has(var6)) {
            this.restoreFields(field(var1, var6), var2.getJSONObject(var6));
         }
      }

      if (var2.has("stove")) {
         this.restoreFields(var1, var2.getJSONObject("stove"));
      }

      if (var2.has("hutchBodies")) {
         IsoHutch var8 = (IsoHutch)var1;
         JSONObject var9 = var2.getJSONObject("hutchBodies");

         for (String var11 : var9.keySet()) {
            IsoDeadBody var7 = (IsoDeadBody)this.readObject(var9.getString(var11), var8.getSquare());
            this.adjustObject(var7);
            var8.deadBodiesInside.put(Integer.parseInt(var11), var7);
         }
      }
   }

   private static void synchronizeGlobalObject(IsoObject var0) throws IOException {
      Object var1 = LuaManager.env.rawget("NPCFW_CreatorSyncObject");
      if (var1 == null) {
         throw new IOException("CREATOR_GLOBAL_OBJECT_BRIDGE_UNAVAILABLE");
      } else {
         Object[] var2 = LuaManager.caller.pcall(LuaManager.thread, var1, var0);
         if (var2.length == 0 || !Boolean.TRUE.equals(var2[0])) {
            throw new IOException("GLOBAL_OBJECT_CAPTURE_FAILED: " + Arrays.toString(var2));
         }
      }
   }

   public static JSONArray contents(IsoGridSquare var0) throws IOException {
      JSONArray var1 = new JSONArray();

      for (int var2 = 0; var2 < var0.getObjects().size(); var2++) {
         var1.put(objectContents(var0.getObjects().get(var2)));
      }

      for (IsoMovingObject var3 : var0.getStaticMovingObjects()) {
         var1.put(objectContents(var3));
      }

      return var1;
   }

   private static JSONObject objectContents(IsoObject var0) throws IOException {
      JSONArray var1 = new JSONArray();
      validateTable(var0.getModData(), new IdentityHashMap<>(), 0);

      for (int var2 = 0; var2 < var0.getContainerCount(); var2++) {
         inventoryContents(var0.getContainerByIndex(var2), var1);
      }

      if (var0 instanceof IsoWorldInventoryObject) {
         itemContents(((IsoWorldInventoryObject)var0).getItem(), var1, 0);
      }

      if (var0 instanceof IsoHutch) {
         IsoHutch var6 = (IsoHutch)var0;

         for (int var3 = 0; var3 <= var6.getMaxNestBox(); var3++) {
            NestBox var4 = var6.getNestBox(var3);
            if (var4 != null) {
               for (int var5 = 0; var5 < var4.getEggsNb(); var5++) {
                  itemContents(var4.getEgg(var5), var1, 0);
               }
            }
         }

         for (IsoDeadBody var8 : var6.deadBodiesInside.values()) {
            inventoryContents(var8.getContainer(), var1);
         }
      }

      return new JSONObject().put("class", var0.getClass().getName()).put("sprite", var0.getSprite() == null ? "" : var0.getSprite().name).put("items", var1);
   }

   private static JSONArray vehicleContents(BaseVehicle var0) throws IOException {
      JSONArray var1 = new JSONArray();

      for (int var2 = 0; var2 < var0.getPartCount(); var2++) {
         VehiclePart var3 = var0.getPartByIndex(var2);
         itemContents(var3.getInventoryItem(), var1, 0);
         inventoryContents(var3.getItemContainer(), var1);
      }

      itemContents(var0.getCurrentKey(), var1, 0);
      return var1;
   }

   public static void inventoryContents(ItemContainer var0, JSONArray var1) throws IOException {
      if (var0 != null) {
         for (InventoryItem var3 : var0.getItems()) {
            itemContents(var3, var1, 0);
         }
      }
   }

   public static void verifyInventory(JSONArray var0, JSONArray var1, String var2) throws IOException {
      LinkedHashMap<Object, Integer> var3 = new LinkedHashMap();

      for (int var4 = 0; var4 < 2; var4++) {
         for (Object var7 : var4 == 0 ? var0 : var1) {
            JSONArray var8 = (JSONArray)var7;
            if (var8.length() != 4) {
               throw new IOException(var2 + ": invalid item record");
            }

            String var9 = new JSONArray().put(var8.getString(0)).put(var8.getInt(1)).put(var8.getInt(2)).put(var8.getInt(3)).toString();
            var3.merge(var9, var4 == 0 ? 1 : -1, Integer::sum);
         }
      }

      String var10 = "";
      String var11 = "";

      for (Entry var13 : var3.entrySet()) {
         if ((Integer)var13.getValue() > 0 && var10.isEmpty()) {
            var10 = " missing=" + var13.getValue() + "x" + (String)var13.getKey();
         }

         if ((Integer)var13.getValue() < 0 && var11.isEmpty()) {
            var11 = " unexpected=" + -(Integer)var13.getValue() + "x" + (String)var13.getKey();
         }
      }

      if (!var10.isEmpty() || !var11.isEmpty()) {
         throw new IOException(var2 + var10 + var11);
      }
   }

   static void verifyContents(JSONArray var0, JSONArray var1, String var2) throws IOException {
      if (var0.length() != var1.length()) {
         throw new IOException(var2 + ": expected objects=" + var0.length() + ", actual=" + var1.length());
      } else {
         for (int var3 = 0; var3 < var0.length(); var3++) {
            JSONObject var4 = var0.getJSONObject(var3);
            JSONObject var5 = var1.getJSONObject(var3);
            String var6 = var2 + " object=" + var3;

            for (String var10 : new String[]{"class", "sprite"}) {
               if (!Objects.equals(var4.opt(var10), var5.opt(var10))) {
                  throw new IOException(var6 + " " + var10 + " expected=" + var4.opt(var10) + ", actual=" + var5.opt(var10));
               }
            }

            verifyInventory(var4.getJSONArray("items"), var5.getJSONArray("items"), var6 + " sprite=" + var4.optString("sprite"));
         }
      }
   }

   private static void itemContents(InventoryItem var0, JSONArray var1, int var2) throws IOException {
      if (var0 != null) {
         if (var2 > 32) {
            throw new IOException("NESTED_INVENTORY_TOO_DEEP");
         } else {
            validateTable(var0.getModData(), new IdentityHashMap<>(), 0);
            if (var0.getByteData() != null && !Arrays.asList("CorpseMale", "CorpseFemale", "CorpseAnimal", "Animal", "Generator").contains(var0.getType())) {
               throw new IOException("UNSUPPORTED_ITEM_PAYLOAD: " + var0.getFullType());
            } else {
               var1.put(new JSONArray().put(var0.getFullType()).put(var0.getCondition()).put(var0.getCurrentUses()).put(var0.getCurrentAmmoCount()));
               if (var0 instanceof InventoryContainer) {
                  for (InventoryItem var4 : ((InventoryContainer)var0).getInventory().getItems()) {
                     itemContents(var4, var1, var2 + 1);
                  }
               }

               if (var0 instanceof HandWeapon) {
                  for (WeaponPart var6 : ((HandWeapon)var0).getAllWeaponParts()) {
                     itemContents(var6, var1, var2 + 1);
                  }
               }
            }
         }
      }
   }

   private static void validateTable(KahluaTable var0, IdentityHashMap<KahluaTable, Boolean> var1, int var2) throws IOException {
      if (var0 != null) {
         if (var2 <= 32 && var1.put(var0, true) == null) {
            KahluaTableIterator var3 = var0.iterator();

            while (var3.advance()) {
               if (!(var3.getKey() instanceof String) && !(var3.getKey() instanceof Number)) {
                  throw new IOException("UNSUPPORTED_OBJECT_DATA_KEY");
               }

               Object var4 = var3.getValue();
               if (var4 instanceof KahluaTable) {
                  validateTable((KahluaTable)var4, var1, var2 + 1);
               } else if (!(var4 instanceof String) && !(var4 instanceof Number) && !(var4 instanceof Boolean)) {
                  throw new IOException("UNSUPPORTED_OBJECT_DATA: " + var3.getKey());
               }
            }

            var1.remove(var0);
         } else {
            throw new IOException("CYCLIC_OR_DEEP_OBJECT_DATA");
         }
      }
   }

   private static void validateFootprint(IsoObject var0, JSONArray var1) throws IOException {
      if (var0.getSprite() != null && var0.getSprite().getSpriteGrid() != null) {
         IsoSpriteGrid var2 = var0.getSprite().getSpriteGrid();
         int var3 = var0.getSquare().getX() - var2.getSpriteGridPosX(var0.getSprite());
         int var4 = var0.getSquare().getY() - var2.getSpriteGridPosY(var0.getSprite());

         for (int var5 = 0; var5 < var2.getHeight(); var5++) {
            for (int var6 = 0; var6 < var2.getWidth(); var6++) {
               if (!OmniProject.contains(var1, var3 + var6, var4 + var5, var0.getSquare().getZ())) {
                  throw new IOException("FURNITURE_CROSSES_CLAIM: " + var0.getSprite().name);
               }
            }
         }
      }

      if (var0 instanceof IsoHutch) {
         for (IsoHutch var8 : ((IsoHutch)var0).getAllHutchObjects()) {
            if (var8.getSquare() != null && !OmniProject.contains(var1, var8.getSquare().getX(), var8.getSquare().getY(), var8.getSquare().getZ())) {
               throw new IOException("HUTCH_CROSSES_CLAIM");
            }
         }
      }
   }

   public static JSONArray captureZones(JSONArray var0) throws IOException {
      JSONArray var1 = new JSONArray();

      for (DesignationZone var3 : DesignationZone.allZones) {
         JSONArray var4 = new JSONArray(new int[]{var3.x, var3.y, var3.z, var3.x + var3.w - 1, var3.y + var3.h - 1, var3.z});
         if (OmniProject.overlaps(var0, new JSONArray().put(var4))) {
            for (int var5 = var3.y; var5 < var3.y + var3.h; var5++) {
               for (int var6 = var3.x; var6 < var3.x + var3.w; var6++) {
                  if (!OmniProject.contains(var0, var6, var5, var3.z)) {
                     throw new IOException("ANIMAL_ZONE_CROSSES_CLAIM: " + var3.name);
                  }
               }
            }

            var1.put(new JSONObject().put("name", var3.name).put("type", var3.type).put("bounds", var4));
         }
      }

      return var1;
   }

   public void restoreZones(JSONArray var1, JSONArray var2) {
      for (DesignationZone var4 : new ArrayList<>(DesignationZone.allZones)) {
         JSONArray var5 = new JSONArray(new int[]{var4.x, var4.y, var4.z, var4.x + var4.w - 1, var4.y + var4.h - 1, var4.z});
         if (OmniProject.overlaps(var2, new JSONArray().put(var5))) {
            if (var4 instanceof DesignationZoneAnimal) {
               DesignationZoneAnimal.removeZone((DesignationZoneAnimal)var4, false);
            } else {
               DesignationZone.removeZone(var4, false);
            }
         }
      }

      for (Object var8 : var1) {
         JSONObject var9 = (JSONObject)var8;
         JSONArray var6 = var9.getJSONArray("bounds");
         if (var9.getString("type").equals("AnimalZone")) {
            new DesignationZoneAnimal(var9.getString("name"), var6.getInt(0), var6.getInt(1), var6.getInt(2), var6.getInt(3) + 1, var6.getInt(4) + 1, false);
         } else {
            DesignationZone.addZone(
               var9.getString("type"), var9.getString("name"), var6.getInt(0), var6.getInt(1), var6.getInt(2), var6.getInt(3) + 1, var6.getInt(4) + 1
            );
         }
      }
   }

   public void restore(JSONObject var1, JSONObject var2, JSONArray var3, String var4) throws IOException {
      this.adjusted.clear();
      int var5 = var1.getInt("cx");
      int var6 = var1.getInt("cy");
      byte var7 = 8;
      IsoCell var8 = IsoWorld.instance.currentCell;
      IsoChunk var9 = var8.getChunk(var5, var6);
      if (var9 != null && var9.loaded) {
         for (BaseVehicle var11 : new ArrayList<>(var9.vehicles)) {
            if (OmniProject.contains(var3, var11.getX(), var11.getY(), var11.getZ())) {
               VehiclesDB2.instance.removeVehicle(var11);
               var11.removeFromWorld();
               var11.removeFromSquare();
               var9.vehicles.remove(var11);
            }
         }

         for (IsoMovingObject var32 : new ArrayList<>(var8.getObjectList())) {
            if (var32 instanceof IsoAnimal
               && Math.floorDiv(var32.getXi(), var7) == var5
               && Math.floorDiv(var32.getYi(), var7) == var6
               && OmniProject.contains(var3, var32.getX(), var32.getY(), var32.getZ())) {
               AnimalPopulationManager.getInstance().addToRecentlyRemoved((IsoAnimal)var32);
               var32.removeFromWorld();
               var32.removeFromSquare();
            }
         }

         try (OmniPortability var29 = new OmniPortability(var2, this.delta)) {
            for (Object var12 : var1.getJSONArray("tiles")) {
               JSONObject var13 = (JSONObject)var12;
               int var14 = var13.getInt("x");
               int var15 = var13.getInt("y");
               int var16 = var13.getInt("z");
               if (!OmniProject.contains(var3, var14, var15, var16) || Math.floorDiv(var14, var7) != var5 || Math.floorDiv(var15, var7) != var6) {
                  throw new IOException("TILE_OUTSIDE_CLAIM");
               }

               IsoGridSquare var17 = var9.getGridSquare(Math.floorMod(var14, var7), Math.floorMod(var15, var7), var16);
               IsoGridSquare var18 = IsoGridSquare.getNew(var8, null, var14, var15, var16);
               var18.chunk = var9;
               if (var13.has("data")) {
                  ByteBuffer var19 = buffer(var13.getString("data"));
                  var18.load(var19, this.version, false);
                  if (var19.hasRemaining()
                     || var18.getObjects().size() != var13.getInt("objects")
                     || var18.getStaticMovingObjects().size() != var13.getInt("bodies")) {
                     throw new IOException("INCOMPLETE_TILE_RESTORE: " + var14 + "," + var15 + "," + var16);
                  }

                  for (int var20 = 0; var20 < var18.getObjects().size(); var20++) {
                     this.restoreExtra(var18.getObjects().get(var20), var13.getJSONArray("extras").getJSONObject(var20));
                  }

                  verifyContents(var13.getJSONArray("contents"), contents(var18), "TILE_CONTENTS_MISMATCH: " + var14 + "," + var15 + "," + var16);
                  JSONArray var63 = var13.getJSONArray("trap");
                  var18.setTrapPositionX(var63.getInt(0));
                  var18.setTrapPositionY(var63.getInt(1));
                  var18.setTrapPositionZ(var63.getInt(2));
               }

               if (var17 != null) {
                  for (IsoObject var64 : snapshot(var17.getObjects())) {
                     LuaEventManager.triggerEvent("OnObjectAboutToBeRemoved", var64);
                     var64.removeFromWorld();
                  }

                  for (IsoMovingObject var65 : snapshot(var17.getStaticMovingObjects())) {
                     var65.removeFromWorld();
                  }

                  for (IsoMovingObject var66 : snapshot(var17.getMovingObjects())) {
                     var66.setCurrent(var18);
                     var18.getMovingObjects().add(var66);
                  }

                  var17.getObjects().clear();
                  var17.getSpecialObjects().clear();
                  var17.getWorldObjects().clear();
                  var17.getStaticMovingObjects().clear();
                  var17.getMovingObjects().clear();
               }

               var9.setSquare(Math.floorMod(var14, var7), Math.floorMod(var15, var7), var16, var18);
               if (var13.has("room")) {
                  var18.setRoomID(var13.getLong("room"));
                  var18.setRoom(var9.getRoom(var13.getLong("room")));
               }

               this.adjustTable(var18.getModData());

               for (int var61 = 0; var61 < var18.getObjects().size(); var61++) {
                  IsoObject var67 = var18.getObjects().get(var61);
                  this.adjustObject(var67);
                  var67.addToWorld();
                  LuaEventManager.triggerEvent("OnObjectAdded", var67);
               }

               for (IsoMovingObject var68 : var18.getStaticMovingObjects()) {
                  this.adjustObject(var68);
                  var68.addToWorld();
               }

               var18.RecalcProperties();
               var18.setSquareChanged();
            }

            var9.setCache();

            for (Object var40 : var1.getJSONArray("tiles")) {
               JSONObject var44 = (JSONObject)var40;
               IsoGridSquare var48 = var8.getGridSquare(var44.getInt("x"), var44.getInt("y"), var44.getInt("z"));
               if (var48 != null) {
                  var48.RecalcAllWithNeighbours(true);
                  var48.fixPlacedItemRenderOffsets();
                  MapCollisionData.instance.squareChanged(var48);
                  IsoRegions.squareChanged(var48, true);
                  var48.invalidateRenderChunkLevel(64L);
                  var9.checkPhysicsLater(var48.getZ());
               }
            }

            IsoGridSquare.setRecalcLightTime(-1.0F);
            GameTime.getInstance().lightSourceUpdate = 100.0F;

            for (int var35 = 0; var35 < IsoPlayer.numPlayers; var35++) {
               LosUtil.cachecleared[var35] = true;
            }

            for (Object var41 : var1.getJSONArray("vehicles")) {
               JSONObject var45 = (JSONObject)var41;
               IsoObject var49 = this.readObject(var45.getString("data"), null);
               if (!(var49 instanceof BaseVehicle)) {
                  throw new IOException("INVALID_VEHICLE_RECORD");
               }

               BaseVehicle var51 = (BaseVehicle)var49;
               var51.sqlId = -1;
               var51.chunk = var9;
               verifyInventory(var45.getJSONArray("contents"), vehicleContents(var51), "VEHICLE_CONTENTS_MISMATCH: " + var45.opt("id"));
               var51.setVehicleTowing(null, null, null);
               var51.setVehicleTowedBy(null, null, null);
               var51.setCurrent(var8.getGridSquare(var51.getXi(), var51.getYi(), var51.getZi()));
               this.adjustObject(var51);

               for (int var53 = 0; var53 < var51.getPartCount(); var53++) {
                  VehiclePart var56 = var51.getPartByIndex(var53);
                  this.adjustItem(var56.getInventoryItem());
                  this.adjustContainer(var56.getItemContainer());
               }

               this.adjustItem(var51.getCurrentKey());
               if (var51.animals != null) {
                  for (IsoAnimal var57 : var51.animals) {
                     this.adjustAnimal(var57);
                  }
               }

               var51.getModData().rawset("NPCFW_CreatorVehicle", var4 + "/" + var45.getInt("id"));
               boolean var55 = var51.isPreviouslyEntered();
               var51.setPreviouslyEntered(true);

               try {
                  var9.vehicles.add(var51);
                  var51.addToWorld();
               } finally {
                  var51.setPreviouslyEntered(var55);
               }

               VehiclesDB2.instance.addVehicle(var51);
            }

            for (Object var42 : var1.getJSONArray("animals")) {
               IsoObject var46 = this.readObject(((JSONObject)var42).getString("data"), null);
               if (!(var46 instanceof IsoAnimal)) {
                  throw new IOException("INVALID_ANIMAL_RECORD");
               }

               IsoAnimal var50 = (IsoAnimal)var46;
               this.adjustAnimal(var50);
               var50.setCurrent(var8.getGridSquare(var50.getXi(), var50.getYi(), var50.getZi()));
               var50.addToWorld();
               if (!var8.getObjectList().contains(var50)) {
                  var8.getObjectList().add(var50);
               }

               if (var50.getCurrentSquare() == null) {
                  throw new IOException("ANIMAL_SQUARE_MISSING");
               }

               if (!var50.getCurrentSquare().getMovingObjects().contains(var50)) {
                  var50.getCurrentSquare().getMovingObjects().add(var50);
               }

               var50.setLast(var50.getCurrentSquare());
               var50.setMovingSquareNow();
               var50.getActionContext().setGroup(ActionGroup.getActionGroup(var50.adef.animset));
               var50.getAdvancedAnimator().OnAnimDataChanged(false);
               AnimalInstanceManager var52 = AnimalInstanceManager.getInstance();
               var52.add(var50, var52.allocateID());
            }
         }

         for (int var30 = var9.floorBloodSplats.size() - 1; var30 >= 0; var30--) {
            IsoFloorBloodSplat var38 = var9.floorBloodSplats.get(var30);
            if (OmniProject.contains(var3, var5 * var7 + var38.x, var6 * var7 + var38.y, var38.z)) {
               var9.floorBloodSplats.remove(var30);
            }
         }

         var9.floorBloodSplatsFade.removeIf(var4x -> OmniProject.contains(var3, var5 * var7 + var4x.x, var6 * var7 + var4x.y, var4x.z));

         for (Object var39 : var1.getJSONArray("blood")) {
            JSONObject var43 = (JSONObject)var39;
            IsoFloorBloodSplat var47 = new IsoFloorBloodSplat(
               var43.getFloat("x"), var43.getFloat("y"), var43.getFloat("z"), var43.getInt("type"), (float)(var43.getDouble("hours") + this.delta)
            );
            var47.index = var43.getInt("index");
            var47.fade = var43.getInt("fade");
            var47.chunk = var9;
            if (var43.getBoolean("fading")) {
               var9.floorBloodSplatsFade.add(var47);
            } else {
               var9.floorBloodSplats.add(var47);
            }
         }

         ChunkSaveWorker.instance.AddHotSave(var9);
         this.adjusted.clear();
      } else {
         throw new IOException("CHUNK_NOT_LOADED");
      }
   }

   public static void linkVehicles(JSONObject var0, String var1) throws IOException {
      BaseVehicle var2 = null;
      BaseVehicle var3 = null;

      for (IsoChunk var5 : RemoteWorldAccess.chunks()) {
         for (BaseVehicle var7 : var5.vehicles) {
            Object var8 = var7.getModData().rawget("NPCFW_CreatorVehicle");
            if ((var1 + "/" + var0.getInt("id")).equals(var8)) {
               var2 = var7;
            }

            if ((var1 + "/" + var0.getInt("towing")).equals(var8)) {
               var3 = var7;
            }
         }
      }

      if (var2 != null && var3 != null) {
         var2.addPointConstraint(null, var3, var0.getString("selfAttachment"), var0.getString("otherAttachment"));
         if (var2.getVehicleTowing() != var3) {
            throw new IOException("TRAILER_LINK_FAILED");
         } else {
            VehiclesDB2.instance.updateVehicle(var2);
            VehiclesDB2.instance.updateVehicle(var3);
            ChunkSaveWorker.instance.AddHotSave(var2.chunk);
            ChunkSaveWorker.instance.AddHotSave(var3.chunk);
         }
      } else {
         throw new IOException("TRAILER_LINK_UNAVAILABLE");
      }
   }

   private IsoObject readObject(String var1, IsoGridSquare var2) throws IOException {
      ByteBuffer var3 = buffer(var1);
      IsoObject var4 = IsoObject.factoryFromFileInput(IsoWorld.instance.currentCell, var3);
      if (var4 == null) {
         throw new IOException("Unsupported native object");
      } else {
         var4.setSquare(var2);
         var4.load(var3, this.version, false);
         if (var3.hasRemaining()) {
            throw new IOException("Native object length mismatch");
         } else {
            return var4;
         }
      }
   }

   private int identity(String var1, int var2) {
      if (var2 < 0) {
         return var2;
      } else {
         String var3 = (!var1.equals("item") && !var1.equals("container") ? "" : this.inventoryNamespace) + var1 + ":" + var2;
         if (!this.identities.has(var3)) {
            int var4;
            do {
               var4 = ThreadLocalRandom.current().nextInt(1000000, Integer.MAX_VALUE);
            } while (!this.allocated.add(var4));

            this.identities.put(var3, var4);
         }

         return this.identities.getInt(var3);
      }
   }

   public void adjustContainer(ItemContainer var1) {
      if (var1 != null && this.adjusted.add(var1)) {
         var1.id = this.identity("container", var1.id);

         for (InventoryItem var3 : var1.getItems()) {
            this.adjustItem(var3);
         }
      }
   }

   private void adjustItem(InventoryItem var1) {
      if (var1 != null && this.adjusted.add(var1)) {
         var1.setID(this.identity("item", var1.getID()));
         var1.setKeyId(this.identity("key", var1.getKeyId()));
         var1.setRemoteControlID(this.identity("remote", var1.getRemoteControlID()));
         if (var1.getLastAged() >= 0.0F) {
            var1.setLastAged((float)(var1.getLastAged() + this.delta));
         }

         if (var1 instanceof Food) {
            shiftField(var1, "lastFrozenUpdate", this.delta);
            ((Food)var1).setLastCookMinute(GameTime.getInstance().getMinutes());
         }

         this.adjustTable(var1.getModData());
         if (var1 instanceof InventoryContainer) {
            this.adjustContainer(((InventoryContainer)var1).getInventory());
         }

         if (var1 instanceof HandWeapon) {
            for (WeaponPart var3 : ((HandWeapon)var1).getAllWeaponParts()) {
               this.adjustItem(var3);
            }
         }

         if (var1.getByteData() != null) {
            try {
               ByteBuffer var7 = var1.getByteData().duplicate();
               var7.rewind();
               if (var7.getInt() != 1465271634 || var7.getInt() != this.version) {
                  throw new IOException("Unsupported embedded item version");
               }

               IsoObject var8;
               if (!var1.isHumanCorpse() && !var1.isAnimalCorpse()) {
                  if (var1.getType().equals("Animal")) {
                     var8 = new IsoAnimal(IsoWorld.instance.currentCell);
                  } else {
                     if (!var1.getType().equals("Generator")) {
                        throw new IOException("Unsupported item payload: " + var1.getFullType());
                     }

                     var8 = new IsoGenerator(IsoWorld.instance.currentCell);
                  }
               } else {
                  var8 = new IsoDeadBody(IsoWorld.instance.currentCell);
               }

               var8.load(var7, this.version, false);
               if (var7.hasRemaining()) {
                  throw new IOException("Incomplete item payload");
               }

               if (var8 instanceof IsoAnimal) {
                  this.adjustAnimal((IsoAnimal)var8);
               } else {
                  this.adjustObject((IsoObject)var8);
               }

               byte[] var4 = WorldInventory.encode(var1x -> var8.save(var1x, false));
               ByteBuffer var5 = ByteBuffer.allocate(var4.length + 6).putInt(1465271634).putInt(this.version).put(var4, 2, var4.length - 2);
               var5.flip();
               var1.byteData = var5;
            } catch (IOException var6) {
               throw new IllegalStateException("Embedded item could not be restored", var6);
            }
         }
      }
   }

   private void adjustObject(IsoObject var1) {
      if (this.adjusted.add(var1)) {
         var1.setKeyId(this.identity("key", var1.getKeyId()));
         this.adjustTable(var1.getModData());

         for (int var2 = 0; var2 < var1.getContainerCount(); var2++) {
            this.adjustContainer(var1.getContainerByIndex(var2));
         }

         if (var1 instanceof IsoWorldInventoryObject) {
            this.adjustItem(((IsoWorldInventoryObject)var1).getItem());
         }

         if (var1 instanceof IsoDeadBody) {
            IsoDeadBody var6 = (IsoDeadBody)var1;
            var6.getObjectID().reset();
            var6.setDeathTime((float)(var6.getDeathTime() + this.delta));
            shiftField(var6, "reanimateTime", this.delta);
         }

         if (var1 instanceof IsoGenerator) {
            shiftField(var1, "lastHour", this.delta);
         }

         if (var1 instanceof IsoBarbecue || var1 instanceof IsoFireplace) {
            shiftField(var1, "lastUpdateTime", this.delta);
         }

         if (var1 instanceof IsoCompost) {
            shiftField(var1, "lastUpdated", this.delta);
         }

         if (var1 instanceof IsoCarBatteryCharger) {
            shiftField(var1, "lastUpdate", this.delta);
            this.adjustItem(((IsoCarBatteryCharger)var1).getBattery());
         }

         if (var1 instanceof IsoHutch) {
            IsoHutch var7 = (IsoHutch)var1;
            var7.lastHourCheck = GameTime.getInstance().getHour();

            for (IsoAnimal var4 : var7.animalInside.values()) {
               this.adjustAnimal(var4);
            }

            for (IsoAnimal var10 : var7.animalOutside) {
               this.adjustAnimal(var10);
            }

            for (int var9 = 0; var9 <= var7.getMaxNestBox(); var9++) {
               NestBox var11 = var7.getNestBox(var9);
               if (var11 != null) {
                  if (var11.animal != null) {
                     this.adjustAnimal(var11.animal);
                  }

                  for (int var5 = 0; var5 < var11.getEggsNb(); var5++) {
                     this.adjustItem(var11.getEgg(var5));
                  }
               }
            }
         }
      }
   }

   private void adjustAnimal(IsoAnimal var1) {
      if (this.adjusted.add(var1)) {
         var1.setAnimalID(this.identity("animal", var1.getAnimalID()));
         var1.itemId = this.identity("item", var1.itemId);
         if (var1.attachBackToMother > 0) {
            var1.attachBackToMother = this.identity("animal", var1.attachBackToMother);
         }

         if (var1.motherId > 0) {
            var1.motherId = this.identity("animal", var1.motherId);
         }

         var1.virtualId = 0.0;
         var1.updateLastTimeSinceUpdate();
         shiftField(var1.getData(), "lastPregnancyTime", this.calendarDelta);
         shiftField(var1.getData(), "lastMilkTimer", this.calendarDelta);
         this.adjustTable(var1.getModData());
      }
   }

   private void adjustTable(KahluaTable var1) {
      if (var1 != null && this.adjusted.add(var1)) {
         if (var1.rawget("typeOfSeed") != null || var1.rawget("nextGrowing") != null) {
            for (String var5 : new String[]{"lastWaterHour", "nextGrowing", "lastGrowTime", "lastWaterTime"}) {
               Object var6 = var1.rawget(var5);
               if (var6 instanceof Number) {
                  var1.rawset(var5, ((Number)var6).doubleValue() + this.farmingDelta);
               }
            }
         }
      }
   }

   private static void shiftField(Object var0, String var1, double var2) {
      Class var4 = var0.getClass();

      while (var4 != null) {
         try {
            Field var5 = var4.getDeclaredField(var1);
            var5.setAccessible(true);
            double var6 = ((Number)var5.get(var0)).doubleValue();
            if (var6 < 0.0) {
               return;
            }

            if (var5.getType() == int.class) {
               var5.setInt(var0, (int)(var6 + var2));
            } else if (var5.getType() == long.class) {
               var5.setLong(var0, (long)(var6 + var2));
            } else if (var5.getType() == float.class) {
               var5.setFloat(var0, (float)(var6 + var2));
            } else if (var5.getType() == double.class) {
               var5.setDouble(var0, var6 + var2);
            }

            return;
         } catch (NoSuchFieldException var8) {
            var4 = var4.getSuperclass();
         } catch (ReflectiveOperationException var9) {
            throw new IllegalStateException("Cannot restore timer " + var1, var9);
         }
      }

      throw new IllegalStateException("Unsupported timer " + var0.getClass().getName() + "." + var1);
   }
}
