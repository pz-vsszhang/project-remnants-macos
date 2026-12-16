package npcfw.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map.Entry;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoGameCharacter.TorchInfo;
import zombie.inventory.InventoryItem;
import zombie.iso.IsoWorld;
import zombie.iso.LightingJNI;
import zombie.network.GameServer;

public final class NPCEquipmentLightSystem {
   private static final int TORCH_ID_BASE = 1000000;
   private static int nextTorchId = 1000000;
   private static final IdentityHashMap<IsoPlayer, IdentityHashMap<InventoryItem, NPCEquipmentLightSystem.TrackedTorch>> tracked = new IdentityHashMap<>();
   private static final ArrayList<InventoryItem> activeItems = new ArrayList<>(4);
   private static final TorchInfo torchInfo = new TorchInfo();
   private static int updateStamp = 1;

   private NPCEquipmentLightSystem() {
   }

   public static void update(Collection<IsoNPC> var0, IsoPlayer var1) {
      if (!isRendererReady()) {
         clearTrackedLights();
      } else {
         int var2 = nextStamp();
         if (var0 != null) {
            for (IsoNPC var4 : var0) {
               updateCharacter(var4, var2);
            }
         }

         updateCharacter(var1, var2);
         removeStaleTorches(var2);
      }
   }

   public static void release(IsoPlayer var0) {
      if (var0 != null) {
         var var1 = tracked.remove(var0);
         if (var1 != null) {
            for (NPCEquipmentLightSystem.TrackedTorch var3 : var1.values()) {
               removeTorch(var3.id);
            }
         }
      }
   }

   public static void reset() {
      clearTrackedLights();
      nextTorchId = 1000000;
      updateStamp = 1;
   }

   private static void updateCharacter(IsoPlayer var0, int var1) {
      if (shouldRender(var0)) {
         activeItems.clear();

         try {
            var0.getActiveLightItems(activeItems);
         } catch (Throwable var7) {
            return;
         }

         for (InventoryItem var3 : activeItems) {
            if (var3 != null && var3.isEmittingLight()) {
               NPCEquipmentLightSystem.TrackedTorch var4 = getOrCreate(var0, var3);
               var4.lastSeenStamp = var1;

               try {
                  torchInfo.set(var0, var3);
                  LightingJNI.updateTorch(
                     var4.id,
                     torchInfo.x,
                     torchInfo.y,
                     torchInfo.z + 32.0F,
                     torchInfo.r,
                     torchInfo.g,
                     torchInfo.b,
                     torchInfo.angleX,
                     torchInfo.angleY,
                     torchInfo.dist,
                     torchInfo.strength,
                     torchInfo.cone,
                     torchInfo.dot,
                     torchInfo.focusing
                  );
               } catch (Throwable var6) {
               }
            }
         }
      }
   }

   private static boolean shouldRender(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else if (var0 instanceof IsoNPC && ((IsoNPC)var0).isPossessed()) {
         return false;
      } else if (NPCPossession.getCursorControlledPlayer() == var0) {
         return false;
      } else {
         try {
            return !var0.isDead() && !var0.isOnDeathDone() && var0.getCurrentSquare() != null;
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private static boolean isRendererReady() {
      try {
         return !GameServer.server && LightingJNI.init && IsoWorld.instance != null && IsoWorld.instance.currentCell != null;
      } catch (Throwable var1) {
         return false;
      }
   }

   private static NPCEquipmentLightSystem.TrackedTorch getOrCreate(IsoPlayer var0, InventoryItem var1) {
      IdentityHashMap var2 = tracked.get(var0);
      if (var2 == null) {
         var2 = new IdentityHashMap();
         tracked.put(var0, var2);
      }

      NPCEquipmentLightSystem.TrackedTorch var3 = (NPCEquipmentLightSystem.TrackedTorch)var2.get(var1);
      if (var3 == null) {
         var3 = new NPCEquipmentLightSystem.TrackedTorch(nextTorchId());
         var2.put(var1, var3);
      }

      return var3;
   }

   private static void removeStaleTorches(int var0) {
      Iterator var1 = tracked.entrySet().iterator();

      while (var1.hasNext()) {
         IdentityHashMap var2 = (IdentityHashMap)((Entry)var1.next()).getValue();
         Iterator var3 = var2.values().iterator();

         while (var3.hasNext()) {
            NPCEquipmentLightSystem.TrackedTorch var4 = (NPCEquipmentLightSystem.TrackedTorch)var3.next();
            if (var4.lastSeenStamp != var0) {
               removeTorch(var4.id);
               var3.remove();
            }
         }

         if (var2.isEmpty()) {
            var1.remove();
         }
      }
   }

   private static void clearTrackedLights() {
      for (var var1 : tracked.values()) {
         for (NPCEquipmentLightSystem.TrackedTorch var3 : var1.values()) {
            removeTorch(var3.id);
         }
      }

      tracked.clear();
   }

   private static void removeTorch(int var0) {
      try {
         if (!GameServer.server && LightingJNI.init) {
            LightingJNI.removeTorch(var0);
         }
      } catch (Throwable var2) {
      }
   }

   private static int nextStamp() {
      if (updateStamp == Integer.MAX_VALUE) {
         updateStamp = 1;

         for (var var1 : tracked.values()) {
            for (NPCEquipmentLightSystem.TrackedTorch var3 : var1.values()) {
               var3.lastSeenStamp = 0;
            }
         }
      }

      return updateStamp++;
   }

   private static int nextTorchId() {
      if (nextTorchId == Integer.MAX_VALUE) {
         nextTorchId = 1000000;
      }

      return nextTorchId++;
   }

   private static final class TrackedTorch {
      private final int id;
      private int lastSeenStamp;

      private TrackedTorch(int var1) {
         this.id = var1;
      }
   }
}
