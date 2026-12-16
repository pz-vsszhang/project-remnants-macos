package npcfw.core;

import java.util.ArrayList;
import java.util.Collection;
import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.data.NPCData;
import npcfw.tasks.NPCTaskRunner;
import zombie.characters.IsoPlayer;
import zombie.inventory.InventoryItem;

public class NPCController {
   private final IsoNPC npc;

   public static NPCController get(IsoPlayer var0) {
      if (!(var0 instanceof IsoNPC)) {
         return null;
      } else {
         IsoNPC var1 = (IsoNPC)var0;
         NPCController var2 = var1.getCachedController();
         if (var2 == null) {
            var2 = new NPCController(var1);
            var1.setCachedController(var2);
         }

         return var2;
      }
   }

   public static boolean has(IsoPlayer var0) {
      return var0 instanceof IsoNPC;
   }

   public static void register(IsoPlayer var0, NPCController var1) {
   }

   public static void unregister(IsoPlayer var0) {
   }

   public static void clearAll() {
   }

   public static Collection<NPCController> all() {
      ArrayList var0 = new ArrayList();

      for (IsoNPC var2 : NPCManager.getInstance().getPhasedInNPCs()) {
         var0.add(get(var2));
      }

      return var0;
   }

   public NPCController(IsoNPC var1) {
      this.npc = var1;
   }

   public IsoPlayer getPlayer() {
      return this.npc;
   }

   public IsoNPC getNpc() {
      return this.npc;
   }

   public NPCData getNpcData() {
      return this.npc.getNPCData();
   }

   public Blackboard getBlackboard() {
      return this.npc.getBlackboard();
   }

   public BehaviorNode getBehaviorTree() {
      return this.npc.getBehaviorTree();
   }

   public void setBehaviorTree(BehaviorNode var1) {
      this.npc.setBehaviorTree(var1);
   }

   public NPCTaskRunner getTaskRunner() {
      return this.npc.getTaskRunner();
   }

   public boolean isPossessed() {
      return this.npc.isPossessed();
   }

   public void setPossessed(boolean var1) {
      this.npc.setPossessed(var1);
   }

   public void equipWithDelay(InventoryItem var1, int var2) {
      this.npc.equipWithDelay(var1, var2);
   }

   public boolean isEquipping() {
      return this.npc.isEquipping();
   }

   public void tickAI() {
      this.npc.tickAI();
   }

   public void syncToData() {
      this.npc.syncToData();
   }

   public void reset() {
      this.npc.resetForPool();
   }
}
