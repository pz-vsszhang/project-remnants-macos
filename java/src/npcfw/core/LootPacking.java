package npcfw.core;

import java.util.ArrayList;
import java.util.List;
import zombie.characters.IsoPlayer;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.InventoryContainer;
import zombie.scripting.objects.ItemBodyLocation;

/** One transfer batch. Reserve raw bag space and reduced character load separately. */
public final class LootPacking {
   private final IsoPlayer actor;
   private final List<InventoryContainer> bags = new ArrayList<>();
   private final float[] reserved;
   private float load;
   private final java.util.IdentityHashMap<InventoryItem, ItemContainer> destinations = new java.util.IdentityHashMap<>();
   boolean weightBlocked;

   LootPacking(IsoPlayer actor) {
      this.actor = actor;
      load = actor.getInventoryWeight();
      InventoryItem back = actor.getWornItem(ItemBodyLocation.BACK);
      for (InventoryItem item : actor.getInventory().getItems()) {
         if (item instanceof InventoryContainer && actor.isEquipped(item)) {
            bags.add((InventoryContainer)item);
         }
      }
      // Stable within each tier, even when several pouches have equal reduction.
      bags.sort(java.util.Comparator.comparingInt(bag -> bag == back ? 0 :
         actor.getWornItems().contains(bag) ? 1 : 2));
      reserved = new float[bags.size()];
   }

   // All destinations share the first heavy-load band. Avoid entering level two.
   static float limit(IsoPlayer actor) {
      return Math.min(actor.getInventory().getEffectiveCapacity(actor), Math.nextDown(actor.getMaxWeight() * 1.25F));
   }

   private int target(InventoryItem item, float weight) {
      ItemContainer main = actor.getInventory();
      // The existing transfer executor takes custody in main before stowing.
      if (!main.isItemAllowed(item) || !main.hasRoomFor(actor, weight)) return -1;
      for (int i = 0; i < bags.size(); i++) {
         InventoryContainer bag = bags.get(i);
         ItemContainer inside = bag.getInventory();
         if (bag == item || inside == null || !inside.isItemAllowed(item) || !inside.hasRoomFor(actor, weight)) continue;
         if (inside.getCapacityWeight() + reserved[i] + weight > inside.getEffectiveCapacity(actor)) continue;
         if (load + reduced(bag, weight) <= limit(actor)) return i;
      }
      if (load + weight <= limit(actor)) return bags.size();
      weightBlocked = true;
      return -1;
   }

   private static float reduced(InventoryContainer bag, float weight) {
      return weight * (1F - Math.max(0, Math.min(100, bag.getWeightReduction())) / 100F);
   }

   boolean reserve(InventoryItem item) {
      return reserve(item, 0);
   }

   private boolean reserve(InventoryItem item, int amount) {
      float weight = item.getUnequippedWeight();
      if (amount > 0 && amount < item.getCount()) weight *= (float)amount / item.getCount();
      int i = target(item, weight);
      if (i < 0) return false;
      if (i < bags.size()) {
         destinations.put(item, bags.get(i).getInventory());
         reserved[i] += weight;
         load += reduced(bags.get(i), weight);
      } else {
         load += weight;
      }
      return true;
   }

   int fittingCount(InventoryItem item, int requested) {
      int low = 0, high = requested;
      float unit = item.getUnequippedWeight() / Math.max(1, item.getCount());
      while (low < high) {
         int mid = (low + high + 1) / 2;
         if (target(item, unit * mid) >= 0) low = mid;
         else high = mid - 1;
      }
      return low;
   }

   /** Recheck after walking or animation, before anything leaves the source. */
   public static LootPacking plan(IsoPlayer actor, List<InventoryItem> items, int amount) {
      LootPacking plan = new LootPacking(actor);
      for (InventoryItem item : items) {
         if (!plan.reserve(item, amount)) return null;
      }
      return plan;
   }

   public void stow(List<InventoryItem> items) {
      for (InventoryItem item : items) {
         ItemContainer inside = destinations.get(item);
         if (inside != null && item.getContainer() == actor.getInventory() && inside.hasRoomFor(actor, item)) {
            inside.AddItem(item);
            actor.getInventory().setDrawDirty(true);
            inside.setDrawDirty(true);
         }
      }
   }
}
