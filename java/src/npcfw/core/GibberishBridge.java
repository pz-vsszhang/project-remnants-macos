package npcfw.core;

import npcfw.ai.bt.Blackboard;
import npcfw.conversation.LLMConversationService;
import npcfw.data.NPCData;
import zombie.Lua.LuaManager;
import zombie.characters.IsoZombie;

public final class GibberishBridge {
   private GibberishBridge() {
   }

   public static void emit(IsoNPC var0, String var1, Object var2, Object var3, int var4, String var5) {
      if (var0 != null && var1 != null) {
         if (var0.getVehicle() == null || !(var3 instanceof IsoZombie)) {
            try {
               if (LuaManager.env == null || LuaManager.thread == null || LuaManager.caller == null) {
                  return;
               }

               Object var6 = LuaManager.env.rawget("NPCFW_Gibberish_emit");
               if (var6 == null) {
                  return;
               }

               LuaManager.caller.protectedCall(LuaManager.thread, var6, var0, var1, var2, var3, (double)Math.max(0, var4), var5 == null ? "" : var5);
            } catch (Throwable var7) {
            }
         }
      }
   }

   public static void emit(IsoNPC var0, String var1) {
      emit(var0, var1, null, null, 0, "");
   }

   public static void taskChanged(IsoNPC var0, String var1, String var2) {
      if (var0 != null && var2 != null) {
         try {
            if (LuaManager.env == null || LuaManager.thread == null || LuaManager.caller == null) {
               return;
            }

            Object var3 = LuaManager.env.rawget("NPCFW_Gibberish_taskChanged");
            if (var3 == null) {
               return;
            }

            LuaManager.caller.protectedCall(LuaManager.thread, var3, var0, var1 == null ? "" : var1, var2);
         } catch (Throwable var4) {
         }
      }
   }

   public static void observe(IsoNPC var0) {
      if (var0 != null) {
         try {
            LLMConversationService.getInstance().observe(var0);
         } catch (Throwable var4) {
         }

         try {
            if (LuaManager.env == null || LuaManager.thread == null || LuaManager.caller == null) {
               return;
            }

            Object var1 = LuaManager.env.rawget("NPCFW_Gibberish_observe");
            if (var1 == null) {
               return;
            }

            Blackboard var2 = var0.getBlackboard();
            NPCData var3 = var0.getNPCData();
            LuaManager.caller
               .protectedCall(
                  LuaManager.thread,
                  var1,
                  var0,
                  var3 != null && var3.currentSafehouseTask != null ? var3.currentSafehouseTask : "IDLE",
                  var2 != null && var2.getBool("inCombat", false),
                  var2 != null ? var2.getFollowTarget() : null
               );
         } catch (Throwable var5) {
         }
      }
   }
}
