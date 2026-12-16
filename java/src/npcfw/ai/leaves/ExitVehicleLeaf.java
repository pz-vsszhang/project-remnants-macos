package npcfw.ai.leaves;

import npcfw.ai.bt.BehaviorNode;
import npcfw.ai.bt.Blackboard;
import npcfw.core.NPCPossession;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;

public class ExitVehicleLeaf extends BehaviorNode {
   private static final String BB_RETURN_ORDER = "vehicle.returnOrder";
   private static final String BB_EXIT_REQUESTED = "vehicle.exitRequested";
   private static final String BB_EXIT_TICKS = "vehicle.exitTicks";
   private static final String BB_EXIT_DRAINED_TICKS = "vehicle.exitDrainedTicks";
   private static final String BB_EXIT_VEHICLE = "vehicle.exitVehicle";
   private static final int MIN_VANILLA_EXIT_TICKS = 30;
   private static final int EXIT_DRAIN_GRACE_TICKS = 8;
   private static final int VANILLA_EXIT_TIMEOUT_TICKS = 240;

   public ExitVehicleLeaf() {
      super("ExitVehicle");
   }

   public static boolean isExitInProgress(Blackboard var0) {
      return var0 != null && (var0.getBool("vehicle.exitRequested", false) || var0.get("vehicle.exitVehicle") != null);
   }

   public static boolean completeVanillaExit(IsoPlayer var0, Blackboard var1) {
      return var0 != null && var1 != null && isExitInProgress(var1) && VehicleAccess.getCurrentVehicle(var0) == null;
   }

   @Override
   public BehaviorNode.State evaluate(IsoPlayer var1, Blackboard var2) {
      Object var3 = VehicleAccess.getCurrentVehicle(var1);
      if (var3 == null) {
         if (isExitInProgress(var2)) {
            int var8 = var2.getInt("vehicle.exitTicks", 0) + 1;
            var2.set("vehicle.exitTicks", var8);
            boolean var9 = VehicleAccess.hasTimedActions(var1) || VehicleAccess.isVehicleTransitionActive(var1);
            int var10 = var9 ? 0 : var2.getInt("vehicle.exitDrainedTicks", 0) + 1;
            var2.set("vehicle.exitDrainedTicks", var10);
            if ((var9 || var10 < 8) && var8 < 240) {
               return BehaviorNode.State.RUNNING;
            }

            if (var9) {
               VehicleAccess.clearTimedActions(var1);
            }
         }

         return finish(var1, var2, BehaviorNode.State.SUCCESS);
      } else {
         if (var2.get("vehicle.exitVehicle") != var3) {
            resetExitRequest(var2);
            var2.set("vehicle.exitVehicle", var3);
         }

         if (!VehicleAccess.isStopped(var3)) {
            return BehaviorNode.State.RUNNING;
         } else if (!var2.getBool("vehicle.exitRequested", false)) {
            var2.set("vehicle.exitRequested", true);
            var2.set("vehicle.exitTicks", 0);
            boolean var7 = VehicleAccess.requestVehicleExit(var1);
            if (!var7) {
               var2.set("vehicle.exitRequested", false);
            }

            return BehaviorNode.State.RUNNING;
         } else {
            int var4 = var2.getInt("vehicle.exitTicks", 0) + 1;
            var2.set("vehicle.exitTicks", var4);
            boolean var5 = VehicleAccess.hasTimedActions(var1) || VehicleAccess.isVehicleTransitionActive(var1);
            int var6 = var5 ? 0 : var2.getInt("vehicle.exitDrainedTicks", 0) + 1;
            var2.set("vehicle.exitDrainedTicks", var6);
            if (var4 >= 30 && var6 >= 8 || var4 >= 240) {
               VehicleAccess.clearTimedActions(var1);
               resetExitRequest(var2);
               if (VehicleAccess.exitVehicle(var1)) {
                  return finish(var1, var2, BehaviorNode.State.SUCCESS);
               }
            }

            return BehaviorNode.State.RUNNING;
         }
      }
   }

   private static BehaviorNode.State finish(IsoPlayer var0, Blackboard var1, BehaviorNode.State var2) {
      Object var3 = var1.get("vehicle.returnOrder");
      boolean var4 = var3 == Blackboard.OrderType.FOLLOW || var3 == null && var1.getFollowTarget() != null;
      if (var4) {
         if (var1.getFollowTarget() == null) {
            IsoPlayer var5 = NPCPossession.getCursorControlledPlayer();
            if (var5 != null && var5 != var0) {
               var1.setFollowTarget(var5);
            }
         }

         if (var1.getFollowTarget() != null) {
            var1.setOrder(Blackboard.OrderType.FOLLOW);
            Object var6 = var1.get("vehicle.exitVehicle");
            FollowLeaf.resetAfterVehicleExit(var0, var1, var6);
            VehicleAccess.recoverPostExitMovement(var0);
         } else {
            var1.setOrder(Blackboard.OrderType.STAY);
         }
      } else {
         var1.setOrder(Blackboard.OrderType.STAY);
      }

      resetExitRequest(var1);
      var1.remove("vehicle.returnOrder");
      var1.clearVehicleOrder();
      return var2;
   }

   private static void resetExitRequest(Blackboard var0) {
      if (var0 != null) {
         var0.remove("vehicle.exitRequested");
         var0.remove("vehicle.exitTicks");
         var0.remove("vehicle.exitDrainedTicks");
         var0.remove("vehicle.exitVehicle");
      }
   }
}
