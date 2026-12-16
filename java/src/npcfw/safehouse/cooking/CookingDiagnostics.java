package npcfw.safehouse.cooking;

import java.util.concurrent.atomic.AtomicLong;
import npcfw.core.IsoNPC;
import zombie.debug.DebugLog;

public final class CookingDiagnostics {
   private static final AtomicLong IDS = new AtomicLong();

   String nextJobId() {
      return String.format("cook-%06d", IDS.incrementAndGet());
   }

   void transition(IsoNPC var1, RecipeJob var2, RecipeExecutor.Phase var3, RecipeExecutor.Phase var4, String var5) {
      if (var2 != null && var3 != var4) {
         this.log(var1, var2, "transition " + safe(var3) + " -> " + safe(var4) + suffix(var5));
      }
   }

   void blocked(IsoNPC var1, RecipeJob var2, String var3) {
      if (var2 != null) {
         String var4 = clean(var3, "Waiting for cooking state to change.");
         if (!var4.equals(var2.lastBlockedReason)) {
            var2.lastBlockedReason = var4;
            this.log(var1, var2, "blocked " + var4);
         }
      }
   }

   void clearBlocked(RecipeJob var1) {
      if (var1 != null) {
         var1.lastBlockedReason = "";
         var1.clearBlockedWatchdog();
      }
   }

   void retry(IsoNPC var1, RecipeJob var2, String var3, int var4, int var5) {
      this.log(var1, var2, "retry " + var4 + "/" + var5 + " " + clean(var3, "step failed"));
   }

   void terminal(IsoNPC var1, RecipeJob var2, String var3, String var4) {
      this.log(var1, var2, "terminal " + clean(var3, "failed") + suffix(var4));
   }

   void paused(IsoNPC var1, RecipeJob var2, String var3) {
      if (var2 != null && !var2.pauseLogged) {
         var2.pauseLogged = true;
         this.log(var1, var2, "interrupted" + suffix(var3));
      }
   }

   void resumed(IsoNPC var1, RecipeJob var2) {
      if (var2 != null && var2.pauseLogged) {
         var2.pauseLogged = false;
         this.log(var1, var2, "resumed phase=" + var2.phase);
      }
   }

   private void log(IsoNPC var1, RecipeJob var2, String var3) {
      DebugLog.log(
         "[NPCFW] Cooking job="
            + (var2 != null ? var2.jobId : "unknown")
            + " npc="
            + owner(var1)
            + " request="
            + (var2 != null ? clean(var2.plan.requestedRecipeId, "auto") : "unknown")
            + " stage="
            + (var2 != null ? var2.stageIndex + 1 + "/" + var2.plan.stages.size() : "0/0")
            + " "
            + clean(var3, "")
      );
   }

   private static String owner(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && var0.getNPCData().npcId != null) {
         return var0.getNPCData().npcId;
      } else {
         return var0 != null ? "npc@" + System.identityHashCode(var0) : "unknown";
      }
   }

   private static String suffix(Object var0) {
      String var1 = var0 != null ? var0.toString().trim() : "";
      return var1.isEmpty() ? "" : " " + var1;
   }

   private static String safe(Object var0) {
      return var0 != null ? var0.toString() : "none";
   }

   private static String clean(String var0, String var1) {
      return var0 != null && !var0.trim().isEmpty() ? var0.trim() : var1;
   }
}
