package npcfw.tasks;

import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.InventoryItemFactory;

public class EquipItemExecutor implements NPCTaskExecutor {
   private static final String TASK_TYPE = "EquipItem";

   @Override
   public String getTaskType() {
      return "EquipItem";
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      if (var2.itemType != null && !var2.itemType.isEmpty()) {
         try {
            InventoryItem var3 = InventoryItemFactory.CreateItem(var2.itemType);
            if (var3 == null) {
               DebugLog.log("[NPCFW] EquipItem task failed: could not create item " + var2.itemType);
               var2.fail();
               return;
            }

            var1.getInventory().AddItem(var3);
            var1.setPrimaryHandItem(var3);
            if (var3.isTwoHandWeapon() && !var3.isRequiresEquippedBothHands()) {
               var1.setSecondaryHandItem(var3);
            } else if (var3.isRequiresEquippedBothHands()) {
               var1.setSecondaryHandItem(var3);
            }

            DebugLog.log("[NPCFW] NPC " + var1.getUsername() + " equipped " + var2.itemType);
            var2.complete();
         } catch (Exception var4) {
            DebugLog.log("[NPCFW] EquipItem exception: " + var4.getMessage());
            var2.fail();
         }
      } else {
         DebugLog.log("[NPCFW] EquipItem task failed: no itemType specified.");
         var2.fail();
      }
   }

   @Override
   public void onTick(IsoPlayer var1, NPCTask var2, float var3) {
      if (!var2.isDone()) {
         var2.complete();
      }
   }

   @Override
   public void onCancel(IsoPlayer var1, NPCTask var2) {
   }
}
