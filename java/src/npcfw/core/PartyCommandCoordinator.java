package npcfw.core;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Map.Entry;
import npcfw.safehouse.SafehouseFarmCareJob;
import npcfw.safehouse.SafehouseFarmProductionJob;
import npcfw.safehouse.SafehouseFarmerJob;
import npcfw.safehouse.SafehouseFoodSystem;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseLumberjackJob;
import npcfw.safehouse.guard.SafehouseGuardJob;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.safehouse.social.SafehouseSocialSystem;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;

public final class PartyCommandCoordinator {
   public static final String COMMAND_BREAK = "break";
   public static final String COMMAND_RELOAD = "reload";
   public static final String COMMAND_LOOT = "loot";
   public static final String STATUS_ACCEPTED = "accepted";
   public static final String STATUS_BUSY = "busy";
   public static final String STATUS_CRITICAL_WORK = "critical_work";
   public static final String STATUS_DEAD = "dead";
   public static final String STATUS_INVENTORY_FULL = "inventory_full";
   public static final String STATUS_INVALID = "invalid";
   public static final String STATUS_NO_BUILDING = "no_building";
   public static final String STATUS_NO_LOOT = "no_loot";
   public static final String STATUS_OWN_SAFEHOUSE = "own_safehouse";
   private static final int QUEUE_START_GRACE_TICKS = 8;
   private static final int QUEUE_END_GRACE_TICKS = 3;
   private static final Map<IsoPlayer, PartyCommandCoordinator.State> ACTIVE = new IdentityHashMap<>();

   private PartyCommandCoordinator() {
   }

   public static synchronized String begin(IsoPlayer var0, String var1) {
      return begin(var0, var1, null);
   }

   public static synchronized String begin(IsoPlayer var0, String var1, IsoPlayer var2) {
      return begin(var0, var1, var2, Command.fromId(var1));
   }

   static String beginHaul(IsoNPC npc) {
      return begin(npc, "haul", null, Command.HAUL);
   }

   private static String begin(IsoPlayer var0, String var1, IsoPlayer var2, Command var3) {
      if (var3 == null) {
         return "invalid";
      } else if (!isLiving(var0)) {
         return "dead";
      } else {
         PartyCommandCoordinator.State var4 = ACTIVE.get(var0);
         if (var4 != null) {
            if (var3 != PartyCommandCoordinator.Command.RELOAD || var4.command != PartyCommandCoordinator.Command.BREAK) {
               return "busy";
            }

            finish(var0, var4, true, true);
         }

         if (var0 instanceof IsoNPC) {
            IsoNPC var5 = (IsoNPC)var0;
            if (SafehouseFoodSystem.hasActiveRuntimeWork(var5) || SafehouseHaulerJob.hasActiveRuntimeWork(var5)) {
               return "critical_work";
            }
         }

         if (hasAnyTimedAction(var0)) {
            return "busy";
         } else {
            if (var3 == PartyCommandCoordinator.Command.BREAK) {
               IsoPlayer var7 = resolveBreakLeader(var0, var2);
               String var6 = PartyBreakController.begin(var0, var7);
               if (!"accepted".equals(var6)) {
                  return var6;
               }
            } else if (var3 == PartyCommandCoordinator.Command.LOOT) {
               String var8 = PartyBuildingLootController.begin(var0, var2, lootFilter(var1));
               if (!"accepted".equals(var8)) {
                  return var8;
               }
            }

            if (var0 instanceof IsoNPC) {
               IsoNPC var9 = (IsoNPC)var0;
               SafehouseSocialSystem.preemptForPrimaryWork(var9);
               SafehouseLeisureSystem.interrupt(var9);
            }

            pauseJobs(var0, var3);
            ACTIVE.put(var0, new PartyCommandCoordinator.State(var3));
            return "accepted";
         }
      }
   }

   public static synchronized boolean tick(IsoPlayer var0, boolean var1) {
      return tick(var0, 0.0F, var1);
   }

   public static synchronized boolean tick(IsoPlayer var0, float var1, boolean var2) {
      PartyCommandCoordinator.State var3 = ACTIVE.get(var0);
      if (var3 == null) {
         return false;
      } else if (var3.command == Command.HAUL) {
         return PartyHaul.jobs.get(var0).tick(var1, var2);
      } else if (var3.command == PartyCommandCoordinator.Command.BREAK) {
         if (PartyBreakController.tick(var0, var2)) {
            setTask(var0, var3.command);
            return true;
         } else {
            ACTIVE.remove(var0);
            return false;
         }
      } else if (var3.command == PartyCommandCoordinator.Command.LOOT) {
         boolean var6 = PartyBuildingLootController.tick(var0, var1, var2);
         if (var6) {
            setTask(var0, var3.command);
            return true;
         } else if (PartyBuildingLootController.isActive(var0)) {
            return false;
         } else {
            ACTIVE.remove(var0);
            return false;
         }
      } else if (!isLiving(var0)) {
         finish(var0, var3, true, false);
         return false;
      } else {
         boolean var4 = hasAnyTimedAction(var0);
         if (var4) {
            var3.sawTimedAction = true;
            var3.emptyTicks = 0;
            setTask(var0, var3.command);
            return true;
         } else {
            var3.emptyTicks++;
            int var5 = var3.sawTimedAction ? 3 : 8;
            if (var3.emptyTicks <= var5) {
               setTask(var0, var3.command);
               return true;
            } else {
               finish(var0, var3, false, false);
               return false;
            }
         }
      }
   }

   public static synchronized boolean cancel(IsoPlayer var0, boolean var1) {
      return cancel(var0, var1, true);
   }

   public static synchronized boolean cancel(IsoPlayer var0, boolean var1, boolean var2) {
      PartyCommandCoordinator.State var3 = ACTIVE.get(var0);
      if (var3 == null) {
         return false;
      } else {
         finish(var0, var3, var1, var2 && var3.command == PartyCommandCoordinator.Command.BREAK);
         return true;
      }
   }

   public static synchronized String activeCommand(IsoPlayer var0) {
      PartyCommandCoordinator.State var1 = ACTIVE.get(var0);
      return var1 != null ? var1.command.id : "none";
   }

   public static synchronized boolean isActive(IsoPlayer var0) {
      return var0 != null && ACTIVE.containsKey(var0);
   }

   public static synchronized void reset() {
      for (Entry var1 : new IdentityHashMap<>(ACTIVE).entrySet()) {
         finish(
            (IsoPlayer)var1.getKey(),
            (PartyCommandCoordinator.State)var1.getValue(),
            true,
            ((PartyCommandCoordinator.State)var1.getValue()).command == PartyCommandCoordinator.Command.BREAK
         );
      }

      ACTIVE.clear();
      PartyHaul.jobs.clear();
      PartyBreakController.reset();
      PartyBuildingLootController.reset();
   }

   private static void pauseJobs(IsoPlayer var0, PartyCommandCoordinator.Command var1) {
      if (var0 instanceof IsoNPC) {
         IsoNPC var2 = (IsoNPC)var0;
         String var3 = var1.name();
         SafehouseLumberjackJob.pauseForExternalAction(var2, "LUMBERJACK_PAUSED_" + var3);
         SafehouseFarmCareJob.pauseForExternalAction(var2, "FARM_CARE_PAUSED_" + var3);
         SafehouseFarmProductionJob.pauseForExternalAction(var2, "FARM_PRODUCTION_PAUSED_" + var3);
         SafehouseFarmerJob.pauseForExternalAction(var2, "FARM_WATERING_PAUSED_" + var3);
         SafehouseGuardJob.pauseForExternalAction(var2, "GUARD_ARMING_PAUSED_" + var3);
      }
   }

   private static void finish(IsoPlayer var0, PartyCommandCoordinator.State var1, boolean var2, boolean var3) {
      if (var0 != null && var1 != null) {
         ACTIVE.remove(var0);
         if (var1.command == Command.HAUL) {
            PartyHaul.jobs.get(var0).close();
            return;
         }
         if (var1.command == PartyCommandCoordinator.Command.BREAK) {
            PartyBreakController.cancel(var0, var3);
         } else if (var1.command == PartyCommandCoordinator.Command.LOOT) {
            PartyBuildingLootController.cancel(var0);
         }

         if (var2) {
            VehicleAccess.clearTimedActions(var0);
         }
      }
   }

   private static void setTask(IsoPlayer var0, PartyCommandCoordinator.Command var1) {
      if (var0 instanceof IsoNPC) {
         IsoNPC var2 = (IsoNPC)var0;
         if (var2.getNPCData() != null) {
            var2.getNPCData().currentSafehouseTask = var1 == PartyCommandCoordinator.Command.BREAK
               ? "PARTY_TAKING_BREAK"
               : (var1 == PartyCommandCoordinator.Command.LOOT ? "PARTY_LOOTING_BUILDING" : "PARTY_RELOADING");
         }
      }
   }

   private static IsoPlayer resolveBreakLeader(IsoPlayer var0, IsoPlayer var1) {
      if (isLiving(var1)) {
         return var1;
      } else {
         try {
            IsoPlayer var2 = IsoPlayer.getInstance();
            if (isLiving(var2)) {
               return var2;
            }
         } catch (Throwable var3) {
         }

         return isLiving(var0) ? var0 : null;
      }
   }

   private static boolean hasAnyTimedAction(IsoPlayer var0) {
      try {
         return var0 != null && var0.getCharacterActions() != null && !var0.getCharacterActions().isEmpty();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isLiving(IsoPlayer var0) {
      try {
         return var0 != null && var0.isAlive() && !var0.isDead();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static String lootFilter(String var0) {
      int var1 = var0 != null ? var0.indexOf(58) : -1;
      return var1 >= 0 && var1 + 1 < var0.length() ? var0.substring(var1 + 1) : "";
   }

   private static enum Command {
      BREAK("break"),
      RELOAD("reload"),
      LOOT("loot"), HAUL("haul");

      final String id;

      private Command(String nullxx) {
         this.id = nullxx;
      }

      static PartyCommandCoordinator.Command fromId(String var0) {
         if ("break".equalsIgnoreCase(var0)) {
            return BREAK;
         } else if ("reload".equalsIgnoreCase(var0)) {
            return RELOAD;
         } else {
            return var0 != null && var0.toLowerCase().startsWith("loot:") ? LOOT : null;
         }
      }
   }

   private static final class State {
      final PartyCommandCoordinator.Command command;
      boolean sawTimedAction;
      int emptyTicks;

      State(PartyCommandCoordinator.Command var1) {
         this.command = var1;
      }
   }
}
