package npcfw.omni;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import org.json.JSONArray;
import org.json.JSONObject;
import zombie.characters.IsoPlayer;
import zombie.core.skinnedmodel.visual.HumanVisual;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.ItemPickerJava;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.Food;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.iso.IsoChunk;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoDeadBody;
import zombie.scripting.objects.ItemBodyLocation;
import zombie.scripting.objects.ResourceLocation;

public final class WorldTransfers {
   private static final List<JSONObject> journal = new ArrayList<>();
   private static final Map<Long, List<JSONObject>> byChunk = new HashMap<>();
   private static long serial;
   private static final Set<Long> confirmed = new HashSet<>();

   public static JSONArray json() {
      JSONArray var0 = new JSONArray();

      for (JSONObject var2 : journal) {
         if (!confirmed.contains(var2.getLong("id"))) {
            var0.put(var2);
         }
      }

      return var0;
   }

   public static long sequence() {
      return serial;
   }

   public static int pendingCount() {
      return journal.size() - confirmed.size();
   }

   public static void load(JSONArray var0, long var1) {
      reset();
      if (var0.length() > 1000000) {
         throw new IllegalArgumentException("Transfer journal too large");
      } else {
         for (Object var4 : var0) {
            index((JSONObject)var4);
         }

         if (var1 < serial) {
            throw new IllegalArgumentException("Invalid transfer sequence");
         } else {
            serial = var1;
         }
      }
   }

   public static void reset() {
      journal.clear();
      byChunk.clear();
      confirmed.clear();
      serial = 0L;
   }

   public static void committed() {
      journal.removeIf(var0 -> confirmed.contains(var0.getLong("id")));

      for (var var1 : byChunk.values()) {
         var1.removeIf(var0 -> confirmed.contains(var0.getLong("id")));
      }

      byChunk.values().removeIf(List::isEmpty);
      confirmed.clear();
   }

   private static long key(int var0, int var1) {
      byte var2 = 8;
      return (long)Math.floorDiv(var0, var2) << 32 ^ Math.floorDiv(var1, var2) & 4294967295L;
   }

   private static void index(JSONObject var0) {
      long var1 = var0.getLong("id");
      if (var1 <= serial) {
         throw new IllegalArgumentException("Unordered transfer journal");
      } else {
         serial = var1;
         journal.add(var0);
         byChunk.computeIfAbsent(key(var0.getInt("x"), var0.getInt("y")), var0x -> new ArrayList<>()).add(var0);
      }
   }

   public static void reconcile(IsoChunk var0) {
      List<JSONObject> var1 = byChunk.get((long)var0.wx << 32 ^ var0.wy & 4294967295L);
      if (var1 != null) {
         byte var2 = 8;

         for (JSONObject var4 : var1) {
            IsoGridSquare var5 = var0.getGridSquare(Math.floorMod(var4.getInt("x"), var2), Math.floorMod(var4.getInt("y"), var2), var4.getInt("z"));
            if (var5 != null) {
               try {
                  Object var6 = var5.getModData().rawget("OmniTransfer");
                  if (var6 instanceof Number && ((Number)var6).longValue() >= var4.getLong("id")) {
                     confirmed.add(var4.getLong("id"));
                  } else {
                     apply(var4, var5);
                  }
               } catch (Exception var7) {
                  OmniRuntime.fail("Transfer recovery: " + var7);
                  return;
               }
            }
         }
      }
   }

   public static int take(WorldState.Actor var0, IsoObject var1, int var2, int var3) throws IOException {
      return take(var0, var1, var2, var3, false);
   }

   public static int take(WorldState.Actor var0, IsoObject var1, int var2, int var3, boolean var4) throws IOException {
      return take(var0, var1, var2, var3, var4, false);
   }

   static int take(WorldState.Actor var0, IsoObject var1, int var2, int var3, boolean var4, boolean var5) throws IOException {
      if (var0.mode == WorldState.Mode.META && !var0.npc.isDead) {
         WorldTransfers.Backup var6 = new WorldTransfers.Backup(var0);

         try {
            ItemContainer var7 = var1.getContainerByIndex(var2);
            if (var7 == null) {
               return 0;
            } else {
               boolean var8 = !var7.isExplored();
               if (var8) {
                  ItemPickerJava.fillContainer(var7, null);
                  var7.setExplored(true);
               }

               ItemContainer var9 = WorldInventory.decode(WorldInventory.encode(var7), IsoWorld.getWorldVersion());
               ItemContainer var10 = WorldInventory.get(var0);
               ItemContainer var11 = new ItemContainer();
               float var12 = WorldInventory.weight(var10);

               for (InventoryItem var14 : new ArrayList<>(var9.getItems())) {
                  if (var11.getItems().size() >= var3) {
                     break;
                  }

                  InventoryItem var15 = var7.getItemWithID(var14.getID());
                  if (var15 != null
                     && var7.isRemoveItemAllowed(var15)
                     && WorldInventory.useful(var14)
                     && (!var4 || var14 instanceof Food || var14.getFluidContainerFromSelfOrWorldItem() != null)
                     && !(var12 + var14.getActualWeight() > 12.0F)) {
                     var9.Remove(var14);
                     var11.AddItem(var14);
                     var12 += var14.getActualWeight();
                  }
               }

               if (var11.getItems().isEmpty()) {
                  var1.getSquare().getChunk().flagForHotSave();
                  return 0;
               } else {
                  JSONObject var18 = entry(var1, var2, "TAKE", var11).put("actor", var0.npc.npcId);
                  if (var8) {
                     var18.put("generated", Base64.getEncoder().encodeToString(WorldInventory.encode(var7)));
                  }


                  for (InventoryItem var16 : new ArrayList<>(var11.getItems())) {
                     var11.Remove(var16);
                     var10.AddItem(var16);
                  }

                  WorldInventory.store(var0);
                  commit(var18);
                  var6.durable = true;
                  if (!var5) {
                     apply(var18, var1.getSquare());
                  }

                  return var18.getInt("count");
               }
            }
         } catch (RuntimeException | IOException var17) {
            var6.failed(var0, var17);
            throw var17;
         }
      } else {
         return 0;
      }
   }

   public static int deposit(WorldState.Actor var0, IsoObject var1, int var2) throws IOException {
      if (var0.mode == WorldState.Mode.META && !var0.npc.isDead) {
         WorldTransfers.Backup var3 = new WorldTransfers.Backup(var0);

         try {
            ItemContainer var4 = var1.getContainerByIndex(var2);
            if (var4 == null) {
               return 0;
            } else {
               boolean var5 = !var4.isExplored();
               if (var5) {
                  ItemPickerJava.fillContainer(var4, null);
                  var4.setExplored(true);
                  var1.getSquare().getChunk().flagForHotSave();
               }

               ItemContainer var6 = WorldInventory.get(var0);
               ItemContainer var7 = new ItemContainer();
               int var8 = 0;
               int var9 = 0;
               int var10 = 0;
               float var11 = 0.0F;

               for (InventoryItem var14 : new ArrayList<>(var6.getItems())) {
                  if (!(var14 instanceof Clothing)
                     && !(var14 instanceof InventoryContainer)
                     && (!(var14 instanceof Food) || var8++ >= 3)
                     && (var14.getFluidContainerFromSelfOrWorldItem() == null || var9++ >= 2)
                     && (!(var14 instanceof HandWeapon) || var10++ >= 1)
                     && var4.isItemAllowed(var14)
                     && var4.hasRoomFor(null, var11 + var14.getActualWeight())) {
                     var6.Remove(var14);
                     var7.AddItem(var14);
                     var11 += var14.getActualWeight();
                  }
               }

               if (var7.getItems().isEmpty()) {
                  return 0;
               } else {
                  JSONObject var16 = entry(var1, var2, "PUT", var7).put("actor", var0.npc.npcId);
                  if (var5) {
                     var16.put("generated", Base64.getEncoder().encodeToString(WorldInventory.encode(var4)));
                  }

                  WorldInventory.store(var0);
                  commit(var16);
                  var3.durable = true;
                  apply(var16, var1.getSquare());
                  return var16.getInt("count");
               }
            }
         } catch (RuntimeException | IOException var15) {
            var3.failed(var0, var15);
            throw var15;
         }
      } else {
         return 0;
      }
   }

   public static void corpse(WorldState.Actor var0) throws IOException {
      WorldTransfers.Backup var1 = new WorldTransfers.Backup(var0);

      try {
         ItemContainer var2 = WorldInventory.get(var0);
         JSONObject var4 = new JSONObject()
            .put("id", serial + 1L)
            .put("kind", "DEAD")
            .put("actor", var0.npc.npcId)
            .put("x", (int)Math.floor(var0.npc.posX))
            .put("y", (int)Math.floor(var0.npc.posY))
            .put("z", (int)var0.npc.posZ)
            .put("payload", Base64.getEncoder().encodeToString(WorldInventory.encode(var2)))
            .put("worldVersion", IsoWorld.getWorldVersion())
            .put("female", var0.npc.isFemale)
            .put("name", var0.npc.displayName)
            .put("deathHours", var0.lastHours)
            .put("hair", var0.npc.hairStyle == null ? "" : var0.npc.hairStyle)
            .put("beard", var0.npc.beardStyle == null ? "" : var0.npc.beardStyle);
         JSONObject var5 = new JSONObject();

         for (Entry var7 : WorldInventory.worn(var0).entrySet()) {
            var5.put((String)var7.getKey(), ((InventoryItem)var7.getValue()).getID());
         }

         var4.put("worn", var5);
         if (var0.npc.humanVisualData != null) {
            if (var0.npc.characterWorldVersion > 0) var4.put("visualVersion", var0.npc.characterWorldVersion);
            var4.put("visual", Base64.getEncoder().encodeToString(var0.npc.humanVisualData));
         }

         var2.removeAllItems();
         WorldInventory.store(var0);
         commit(var4);
         var1.durable = true;
         IsoGridSquare var9 = IsoWorld.instance.currentCell.getGridSquare(var4.getInt("x"), var4.getInt("y"), var4.getInt("z"));
         if (var9 != null) {
            apply(var4, var9);
         }
      } catch (RuntimeException | IOException var8) {
         var1.failed(var0, var8);
         throw var8;
      }
   }

   private static JSONObject entry(IsoObject var0, int var1, String var2, ItemContainer var3) throws IOException {
      IsoGridSquare var4 = var0.getSquare();
      return new JSONObject()
         .put("id", serial + 1L)
         .put("kind", var2)
         .put("x", var4.getX())
         .put("y", var4.getY())
         .put("z", var4.getZ())
         .put("object", var0.getObjectIndex())
         .put("objectType", var0.getClass().getName())
         .put("container", var1)
         .put("containerType", var0.getContainerByIndex(var1).getType())
         .put("payload", Base64.getEncoder().encodeToString(WorldInventory.encode(var3)))
         .put("worldVersion", IsoWorld.getWorldVersion())
         .put("count", var3.getItems().size());
   }

   public static Boolean live(IsoPlayer var0, ItemContainer var1, List<InventoryItem> var2, boolean var3) {
      if (!(var0 instanceof IsoNPC)) {
         return null;
      } else {
         IsoNPC var4 = (IsoNPC)var0;
         if (OmniRuntime.manages(var4.getNPCData()) && var1 != null && var2 != null && !var2.isEmpty()) {
            IsoObject var5 = var1.getParent();
            if (var5 != null && var5.getSquare() != null && var5.getObjectIndex() >= 0) {
               int var6 = var5.getContainerIndex(var1);
               if (var6 < 0) {
                  return null;
               } else {
                  ItemContainer var7 = var3 ? var4.getInventory() : var1;
                  ItemContainer var8 = var3 ? var1 : var4.getInventory();
                  JSONObject var9 = null;
                  boolean var10 = false;
                  boolean var11 = false;
                  boolean var12 = false;

                  try {
                     if (!OmniRuntime.canTransact()) {
                        return false;
                     } else {
                        HashSet var13 = new HashSet();

                        for (InventoryItem var20 : var2) {
                           if (var20.getContainer() != var7 || !var7.contains(var20)) {
                              return false;
                           }

                           var13.add(var20.getID());
                        }

                        ItemContainer var19 = WorldInventory.decode(WorldInventory.encode(var7), IsoWorld.getWorldVersion());

                        for (InventoryItem var16 : new ArrayList<>(var19.getItems())) {
                           if (!var13.contains(var16.getID())) {
                              var19.Remove(var16);
                           }
                        }

                        if (var19.getItems().size() != var2.size()) {
                           throw new IOException("Native item identity changed during serialization");
                        } else {
                           var9 = entry(var5, var6, var3 ? "PUT" : "TAKE", var19).put("actor", var4.getNPCId());
                           if (!var3) {
                              var9.put("generated", Base64.getEncoder().encodeToString(WorldInventory.encode(var7)));
                           } else if (!var1.isExplored()) {
                              ItemPickerJava.fillContainer(var1, null);
                              var1.setExplored(true);
                              var9.put("generated", Base64.getEncoder().encodeToString(WorldInventory.encode(var1)));
                           }

                           var11 = true;

                           for (InventoryItem var23 : var2) {
                              var7.Remove(var23);
                              var8.AddItem(var23);
                           }

                           index(var9);
                           var10 = true;
                           OmniRuntime.checkpoint();
                           var12 = true;
                           stamp(var9, var5.getSquare());
                           return true;
                        }
                     }
                  } catch (Exception var17) {
                     if (var12) {
                        OmniRuntime.fail("World transfer awaiting recovery: " + var17);
                        return true;
                     } else {
                        if (var10) {
                           journal.remove(var9);
                           byChunk.get(key(var9.getInt("x"), var9.getInt("y"))).remove(var9);
                           serial--;
                        }

                        if (var11) {
                           for (InventoryItem var15 : var2) {
                              var8.Remove(var15);
                              if (!var7.contains(var15)) {
                                 var7.AddItem(var15);
                              }
                           }
                        }

                        NPCManager.getInstance().snapshotPersistentBody(var4);
                        OmniRuntime.fail("Transfer stopped: " + var17);
                        return false;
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
   }

   private static void commit(JSONObject var0) throws IOException {
      index(var0);

      try {
         OmniRuntime.checkpoint();
      } catch (IOException var4) {
         journal.remove(journal.size() - 1);
         byChunk.get(key(var0.getInt("x"), var0.getInt("y"))).remove(var0);
         serial--;
         // The caller restores the inventory, its version and equipment indices together.
         throw var4;
      }
   }

   private static void apply(JSONObject var0, IsoGridSquare var1) throws IOException {
      Object var2 = var1.getModData().rawget("OmniTransfer");
      if (!(var2 instanceof Number) || ((Number)var2).longValue() < var0.getLong("id")) {
         String var3 = var0.getString("kind");
         int var4 = var0.getInt("worldVersion");
         ItemContainer var5 = WorldInventory.decode(Base64.getDecoder().decode(var0.getString("payload")), var4);
         if (var3.equals("DEAD")) {
            IsoDeadBody var13 = new IsoDeadBody(IsoWorld.instance.currentCell);

            try {
               Field var14 = IsoDeadBody.class.getDeclaredField("female");
               var14.setAccessible(true);
               var14.setBoolean(var13, var0.getBoolean("female"));
               Field var16 = IsoDeadBody.class.getDeclaredField("baseVisual");
               var16.setAccessible(true);
               var16.set(var13, new HumanVisual(var13));
            } catch (ReflectiveOperationException var12) {
               throw new IOException("Unsupported corpse representation", var12);
            }

            var13.setX(var1.getX() + 0.5F);
            var13.setY(var1.getY() + 0.5F);
            var13.setZ(var1.getZ());
            var13.setCurrent(var1);
            var13.setSquare(var1);
            var13.customName = var0.getString("name");
            var13.setDeathTime(var0.getFloat("deathHours"));
            var13.setForwardDirection(0.0F, 1.0F);
            var13.setReanimateTime(-1.0F);
            var13.setContainer(var5);
            var5.setParent(var13);
            var5.setSourceGrid(var1);
            var13.getModData().rawset("OmniNPC", var0.getString("actor"));
            if (var0.has("visual")) {
               var13.getHumanVisual().load(ByteBuffer.wrap(Base64.getDecoder().decode(var0.getString("visual"))), var0.optInt("visualVersion", var4));
            } else {
               if (!var0.getString("hair").isEmpty()) {
                  var13.getHumanVisual().setHairModel(var0.getString("hair"));
               }

               if (!var0.getString("beard").isEmpty()) {
                  var13.getHumanVisual().setBeardModel(var0.getString("beard"));
               }
            }

            JSONObject var15 = var0.getJSONObject("worn");

            for (InventoryItem var18 : WorldInventory.items(var5)) {
               for (String var11 : var15.keySet()) {
                  if (var18.getID() == var15.getInt(var11)) {
                     var13.getWornItems().setItem(ItemBodyLocation.get(ResourceLocation.of(var11)), var18);
                  }
               }
            }

            var1.addCorpse(var13, false);
         } else {
            int var6 = var0.getInt("object");
            if (var6 < 0 || var6 >= var1.getObjects().size()) {
               if (var3.equals("TAKE")) {
                  stamp(var0, var1);
                  return;
               }

               throw new IOException("Deposit destination no longer exists");
            }

            IsoObject var7 = var1.getObjects().get(var6);
            if (!var7.getClass().getName().equals(var0.getString("objectType"))) {
               throw new IOException("Container identity changed");
            }

            ItemContainer var8 = var7.getContainerByIndex(var0.getInt("container"));
            if (var8 == null || !var8.getType().equals(var0.getString("containerType"))) {
               throw new IOException("Container identity changed");
            }

            if (var0.has("generated")) {
               var8.removeAllItems();
               var8.load(ByteBuffer.wrap(Base64.getDecoder().decode(var0.getString("generated"))), var4);
               var8.setExplored(true);
            }

            for (InventoryItem var10 : new ArrayList<>(var5.getItems())) {
               if (var3.equals("TAKE")) {
                  var8.removeItemWithIDRecurse(var10.getID());
               } else if (!var8.containsID(var10.getID())) {
                  var5.Remove(var10);
                  var8.AddItem(var10);
               }
            }
         }

         stamp(var0, var1);
      }
   }

   private static void stamp(JSONObject var0, IsoGridSquare var1) {
      var1.getModData().rawset("OmniTransfer", (double)var0.getLong("id"));
      var1.getChunk().flagForHotSave();
   }

   private static final class Backup {
      final byte[] inventory;
      final int inventoryVersion;
      final int primary;
      final int secondary;
      final int[] worn;
      boolean durable;

      Backup(WorldState.Actor var1) {
         this.inventory = var1.npc.inventoryData;
         this.inventoryVersion = var1.npc.inventoryWorldVersion;
         this.primary = var1.npc.primaryItemIndex;
         this.secondary = var1.npc.secondaryItemIndex;
         this.worn = var1.npc.wornItemIndexes == null ? null : (int[])var1.npc.wornItemIndexes.clone();
      }

      void failed(WorldState.Actor var1, Exception var2) {
         if (this.durable) {
            OmniRuntime.fail("World transfer awaiting recovery: " + var2);
         } else {
            var1.npc.inventoryData = this.inventory;
            var1.npc.inventoryWorldVersion = this.inventoryVersion;
            var1.npc.primaryItemIndex = this.primary;
            var1.npc.secondaryItemIndex = this.secondary;
            var1.npc.wornItemIndexes = this.worn;
            WorldInventory.invalidate(var1.npc.npcId);
         }
      }
   }
}
