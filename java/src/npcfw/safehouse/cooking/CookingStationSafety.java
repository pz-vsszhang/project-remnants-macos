package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import npcfw.core.IsoNPC;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Food;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoBarbecue;
import zombie.iso.objects.IsoFireplace;
import zombie.iso.objects.IsoStove;

public final class CookingStationSafety {
   private static final String OWNED = "NPCFWCooking";
   private static final Map<ItemContainer, IsoNPC> OWNERS = new WeakHashMap<>();
   private static final Set<ItemContainer> ACTIVE_STATIONS = Collections.newSetFromMap(new WeakHashMap<>());
   private static final Set<ItemContainer> PENDING_SHUTDOWN = Collections.newSetFromMap(new WeakHashMap<>());
   private static final Set<ItemContainer> MANUALLY_STOPPED = Collections.newSetFromMap(new WeakHashMap<>());

   private CookingStationSafety() {
   }

   public static boolean isCookingStation(ItemContainer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            IsoObject var1 = var0.getParent();
            return var1 instanceof IsoStove && !((IsoStove)var1).isMicrowave() || var1 instanceof IsoBarbecue || var1 instanceof IsoFireplace;
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   public static boolean isActive(ItemContainer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            IsoObject var1 = var0.getParent();
            if (var1 instanceof IsoStove) {
               return ((IsoStove)var1).Activated();
            } else if (var1 instanceof IsoBarbecue) {
               return ((IsoBarbecue)var1).isLit();
            } else {
               return var1 instanceof IsoFireplace ? ((IsoFireplace)var1).isLit() : var0.isActive();
            }
         } catch (Throwable var2) {
            return true;
         }
      }
   }

   public static boolean canStart(ItemContainer var0) {
      if (var0 != null && var0.getItems() != null && var0.getItems().isEmpty()) {
         MANUALLY_STOPPED.remove(var0);
      }

      return isCookingStation(var0) && !MANUALLY_STOPPED.contains(var0) && !PENDING_SHUTDOWN.contains(var0) && !isActive(var0);
   }

   public static boolean availableTo(ItemContainer var0, IsoNPC var1) {
      IsoNPC var2 = OWNERS.get(var0);
      return var2 == null || var2 == var1;
   }

   public static boolean claim(ItemContainer var0, IsoNPC var1) {
      if (isCookingStation(var0) && var1 != null && availableTo(var0, var1)) {
         OWNERS.put(var0, var1);
         var0.getParent().getModData().rawset("NPCFWCooking", Boolean.TRUE);
         return true;
      } else {
         return false;
      }
   }

   public static boolean hasUnfinishedWork(ItemContainer var0) {
      IsoObject var1 = var0 != null ? var0.getParent() : null;
      return var1 != null && var1.hasModData() && Boolean.TRUE.equals(var1.getModData().rawget("NPCFWCooking"));
   }

   public static boolean wasStopped(ItemContainer var0) {
      return MANUALLY_STOPPED.contains(var0);
   }

   public static void release(ItemContainer var0, IsoNPC var1) {
      if (OWNERS.get(var0) == var1) {
         turnOff(var0);
         OWNERS.remove(var0);
         clearIfEmpty(var0);
      }
   }

   public static void clearIfEmpty(ItemContainer var0) {
      if (isCookingStation(var0) && availableTo(var0, null) && var0.getItems() != null && var0.getItems().isEmpty()) {
         var0.getParent().getModData().rawset("NPCFWCooking", null);
         MANUALLY_STOPPED.remove(var0);
      }
   }

   public static boolean canClean(ItemContainer var0) {
      return isCookingStation(var0) && availableTo(var0, null) && !CookingContextSnapshot.isPlayerOpened(var0)
         ? !isActive(var0) || hasUnfinishedWork(var0) && turnOff(var0)
         : false;
   }

   public static void release(IsoNPC var0) {
      for (ItemContainer var2 : new ArrayList<>(OWNERS.keySet())) {
         if (OWNERS.get(var2) == var0) {
            release(var2, var0);
         }
      }
   }

   public static void guardFoodUpdate(Food var0) {
      ItemContainer var1 = var0 != null ? var0.getContainer() : null;
      if (isCookingStation(var1) && hasUnfinishedWork(var1)) {
         IsoNPC var2 = OWNERS.get(var1);
         if (var2 == null || !var2.isPossessed()) {
            if (isActive(var1)) {
               if (!ACTIVE_STATIONS.contains(var1)
                  || var0.isCooked()
                  || var0.isBurnt()
                  || var0.isRotten()
                  || var0.isPoison()
                  || var0.getPoisonPower() > 0
                  || !var0.isCookable() && var0.getHeat() >= 1.3F) {
                  turnOff(var1);
               }
            }
         }
      }
   }

   public static boolean turnOn(ItemContainer var0) {
      if (!canStart(var0)) {
         return false;
      } else {
         try {
            var0.setActive(true);
         } catch (Throwable var3) {
         }

         try {
            IsoObject var1 = var0.getParent();
            if (var1 instanceof IsoStove) {
               ((IsoStove)var1).setActivated(true);
            } else if (var1 instanceof IsoBarbecue) {
               ((IsoBarbecue)var1).turnOn();
            } else if (var1 instanceof IsoFireplace) {
               ((IsoFireplace)var1).turnOn();
            }
         } catch (Throwable var2) {
         }

         if (isActive(var0)) {
            ACTIVE_STATIONS.add(var0);
            return true;
         } else {
            turnOff(var0);
            return false;
         }
      }
   }

   public static boolean turnOff(ItemContainer var0) {
      if (var0 == null) {
         return false;
      } else {
         PENDING_SHUTDOWN.add(var0);

         try {
            IsoObject var1 = var0.getParent();
            if (var1 instanceof IsoStove) {
               ((IsoStove)var1).setActivated(false);
            } else if (var1 instanceof IsoBarbecue) {
               ((IsoBarbecue)var1).turnOff();
            } else if (var1 instanceof IsoFireplace) {
               ((IsoFireplace)var1).extinguish();
            }
         } catch (Throwable var3) {
         }

         try {
            var0.setActive(false);
         } catch (Throwable var2) {
         }

         if (isActive(var0)) {
            return false;
         } else {
            PENDING_SHUTDOWN.remove(var0);
            ACTIVE_STATIONS.remove(var0);
            return true;
         }
      }
   }

   public static void markManuallyStopped(ItemContainer var0) {
      if (var0 != null) {
         MANUALLY_STOPPED.add(var0);
         turnOff(var0);
      }
   }

   public static void retryPendingShutdowns() {
      if (!PENDING_SHUTDOWN.isEmpty()) {
         for (ItemContainer var1 : new ArrayList<>(PENDING_SHUTDOWN)) {
            turnOff(var1);
         }
      }
   }

   public static void reset() {
      for (ItemContainer var1 : new ArrayList<>(ACTIVE_STATIONS)) {
         turnOff(var1);
      }

      retryPendingShutdowns();
      MANUALLY_STOPPED.clear();
      OWNERS.clear();
   }
}
