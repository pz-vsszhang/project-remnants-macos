package npcfw.conversation;

import zombie.core.Translator;

final class NPCOrderResponseDirector {
   private static final String[] EMPTY = new String[0];

   private NPCOrderResponseDirector() {
   }

   static String accepted(LLMActionProposal.Type var0, String var1) {
      return choose(startVariants(var0), var1);
   }

   static String confirmation(String var0, String var1) {
      String var2 = var0 != null && !var0.isEmpty() ? var0 : tr("That");
      return choose(new String[]{tr("Confirm_1", var2), tr("Confirm_2", var2), tr("Confirm_3", var2), tr("Confirm_4", var2), tr("Confirm_5", var2)}, var1);
   }

   static String cancelling(String var0) {
      return choose(startVariants(LLMActionProposal.Type.CANCEL), var0);
   }

   static String queued(LLMActionProposal.Type var0) {
      return tr(var0 == LLMActionProposal.Type.FOLLOW ? "QueuedFollow" : "QueuedOrder");
   }

   static String dropping(String var0) {
      return choose(lines("Dropping_"), var0);
   }

   static String dropped(String var0) {
      return choose(lines("Dropped_"), var0);
   }

   static String status(String var0, String var1) {
      String var2 = choose(startVariants(LLMActionProposal.Type.STATUS), var1);
      return var0 != null && !var0.isEmpty() ? tr("StatusReport", var2, var0) : var2;
   }

   static String completed(LLMActionProposal.Type var0, String var1, String var2, String var3) {
      if (!"COMPLETED".equals(var1)) {
         return var2 == null ? "" : var2;
      } else if (var0 != LLMActionProposal.Type.INSPECT && var0 != LLMActionProposal.Type.SCOUT && var0 != LLMActionProposal.Type.COOK) {
         return choose(completionVariants(var0), var3);
      } else {
         return var2 == null ? "" : var2;
      }
   }

   static String[] startVariants(LLMActionProposal.Type var0) {
      if (var0 == null) {
         return EMPTY;
      } else {
         switch (var0) {
            case FETCH:
               return lines("Start_FETCH_");
            case GIVE:
               return lines("Start_GIVE_");
            case STORE:
               return lines("Start_STORE_");
            case TRANSFER:
               return lines("Start_TRANSFER_");
            case PICKUP:
               return lines("Start_PICKUP_");
            case INSPECT:
               return lines("Start_INSPECT_");
            case MOVE:
               return lines("Start_MOVE_");
            case WAIT:
               return lines("Start_WAIT_");
            case FOLLOW:
               return lines("Start_FOLLOW_");
            case LEAD:
               return lines("Start_LEAD_");
            case REGROUP:
               return lines("Start_REGROUP_");
            case RETREAT:
               return lines("Start_RETREAT_");
            case SCOUT:
               return lines("Start_SCOUT_");
            case LOOT:
               return lines("Start_LOOT_");
            case STOP_LOOT:
               return lines("Start_STOP_LOOT_");
            case RELOAD:
               return lines("Start_RELOAD_");
            case BREAK:
               return lines("Start_BREAK_");
            case GET_UP:
               return lines("Start_GET_UP_");
            case STANCE:
               return lines("Start_STANCE_");
            case ROE:
               return lines("Start_ROE_");
            case CQB:
               return lines("Start_CQB_");
            case GUARD:
               return lines("Start_GUARD_");
            case ENGAGE:
               return lines("Start_ENGAGE_");
            case DISENGAGE:
               return lines("Start_DISENGAGE_");
            case JOB:
               return lines("Start_JOB_");
            case COOK:
               return lines("Start_COOK_");
            case CRAFT:
               return lines("Start_CRAFT_");
            case GUARD_CONFIG:
               return lines("Start_GUARD_CONFIG_");
            case FARM:
               return lines("Start_FARM_");
            case LUMBER:
               return lines("Start_LUMBER_");
            case STORAGE:
               return lines("Start_STORAGE_");
            case LOADOUT:
               return lines("Start_LOADOUT_");
            case CONSUME:
               return lines("Start_CONSUME_");
            case READ:
               return lines("Start_READ_");
            case TREAT:
               return lines("Start_TREAT_");
            case CHORE:
               return lines("Start_CHORE_");
            case MAINTAIN:
               return lines("Start_MAINTAIN_");
            case SLEEP:
               return lines("Start_SLEEP_");
            case RESUPPLY:
               return lines("Start_RESUPPLY_");
            case ENTER_VEHICLE:
               return lines("Start_ENTER_VEHICLE_");
            case EXIT_VEHICLE:
               return lines("Start_EXIT_VEHICLE_");
            case DRIVE:
               return lines("Start_DRIVE_");
            case FOLLOW_VEHICLE:
               return lines("Start_FOLLOW_VEHICLE_");
            case STOP_DRIVING:
               return lines("Start_STOP_DRIVING_");
            case SPEED:
               return lines("Start_SPEED_");
            case CANCEL:
               return lines("Start_CANCEL_");
            case STATUS:
               return lines("Start_STATUS_");
            case NONE:
            default:
               return EMPTY;
         }
      }
   }

   private static String[] completionVariants(LLMActionProposal.Type var0) {
      switch (var0) {
         case FETCH:
         case GIVE:
         case STORE:
         case TRANSFER:
         case PICKUP:
            return lines("Complete_FETCH_");
         case INSPECT:
         case WAIT:
         case FOLLOW:
         case SCOUT:
         case LOOT:
         case STOP_LOOT:
         case GET_UP:
         case STANCE:
         case ROE:
         case CQB:
         case GUARD:
         case ENGAGE:
         case DISENGAGE:
         case JOB:
         case COOK:
         case CRAFT:
         case GUARD_CONFIG:
         case FARM:
         case LUMBER:
         case STORAGE:
         case CHORE:
         case MAINTAIN:
         default:
            return lines("Complete_DEFAULT_");
         case MOVE:
         case LEAD:
         case REGROUP:
         case RETREAT:
         case ENTER_VEHICLE:
         case EXIT_VEHICLE:
            return lines("Complete_MOVE_");
         case RELOAD:
            return lines("Complete_RELOAD_");
         case BREAK:
         case SLEEP:
            return lines("Complete_BREAK_");
         case LOADOUT:
            return lines("Complete_LOADOUT_");
         case CONSUME:
            return lines("Complete_CONSUME_");
         case READ:
            return lines("Complete_READ_");
         case TREAT:
            return lines("Complete_TREAT_");
         case RESUPPLY:
            return lines("Complete_RESUPPLY_");
         case DRIVE:
         case FOLLOW_VEHICLE:
         case STOP_DRIVING:
         case SPEED:
            return lines("Complete_DRIVE_");
      }
   }

   private static String[] lines(String var0) {
      return new String[]{tr(var0 + "1"), tr(var0 + "2"), tr(var0 + "3"), tr(var0 + "4"), tr(var0 + "5")};
   }

   private static String tr(String var0, Object... var1) {
      return Translator.getText("IGUI_NPCFW_OrderSpeech_" + var0, var1);
   }

   private static String choose(String[] var0, String var1) {
      return var0 != null && var0.length != 0 ? var0[Math.floorMod(var1 == null ? 0 : var1.hashCode(), var0.length)] : "";
   }
}
