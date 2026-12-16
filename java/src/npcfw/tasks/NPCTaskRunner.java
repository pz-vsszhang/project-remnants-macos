package npcfw.tasks;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import npcfw.debug.PathfindingDebug;
import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;

public class NPCTaskRunner {
   private static final int MAX_QUEUED_TASKS = 32;
   private static final HashMap<String, NPCTaskExecutor> executorRegistry = new HashMap<>();
   private NPCTask activeTask;
   private NPCTaskExecutor activeExecutor;
   private final LinkedList<NPCTask> taskQueue = new LinkedList<>();

   public static void registerExecutor(NPCTaskExecutor var0) {
      executorRegistry.put(var0.getTaskType(), var0);
      DebugLog.log("[NPCFW] Registered task executor: " + var0.getTaskType());
   }

   public static NPCTaskExecutor getExecutor(String var0) {
      return executorRegistry.get(var0);
   }

   public LinkedList<NPCTask> getTaskQueue() {
      return this.taskQueue;
   }

   public void addTask(IsoPlayer var1, NPCTask var2) {
      if (var2 != null) {
         if (this.taskQueue.size() >= 32) {
            var2.fail();
            PathfindingDebug.event("task-rejected", var1, taskSummary(var2) + " reason=queue-full");
         } else {
            this.claimMovementOwner(var1, var2);
            this.taskQueue.add(var2);
            PathfindingDebug.event("task-enqueue", var1, taskSummary(var2) + " queue=" + this.taskQueue.size());
         }
      }
   }

   private void claimMovementOwner(IsoPlayer var1, NPCTask var2) {
      if (isMovementTask(var2)) {
         String var3 = var2.getExtraString("source", "");
         if (!var3.isEmpty()) {
            if (isMovementTask(this.activeTask) && !var3.equals(this.activeTask.getExtraString("source", ""))) {
               PathfindingDebug.event(
                  "task-owner-switch",
                  var1,
                  "from=" + this.activeTask.getExtraString("source", "-") + " to=" + var3 + " active=" + taskSummary(this.activeTask)
               );
               this.cancelActive(var1);
            }

            Iterator var4 = this.taskQueue.iterator();

            while (var4.hasNext()) {
               NPCTask var5 = (NPCTask)var4.next();
               if (isMovementTask(var5) && !var3.equals(var5.getExtraString("source", ""))) {
                  if (var5.isActive()) {
                     var5.cancel();
                  }

                  PathfindingDebug.event("task-queue-prune", var1, "owner=" + var3 + " removed=" + taskSummary(var5));
                  var4.remove();
               }
            }
         }
      }
   }

   private static boolean isMovementTask(NPCTask var0) {
      return var0 != null && ("MoveTo".equals(var0.type) || "MoveToSmart".equals(var0.type));
   }

   public void tick(IsoPlayer var1, float var2) {
      if (this.activeTask != null && this.activeTask.isDone()) {
         PathfindingDebug.event("task-terminal", var1, taskSummary(this.activeTask));
         this.activeTask = null;
         this.activeExecutor = null;
      }

      if (this.activeTask == null && !this.taskQueue.isEmpty()) {
         NPCTask var3 = this.taskQueue.removeFirst();
         NPCTaskExecutor var4 = executorRegistry.get(var3.type);
         if (var4 == null) {
            DebugLog.log("[NPCFW] No executor registered for task type '" + var3.type + "'. Skipping.");
            var3.fail();
            return;
         }

         this.activeTask = var3;
         this.activeExecutor = var4;
         this.activeTask.start();
         PathfindingDebug.event("task-start", var1, taskSummary(this.activeTask));
         this.activeExecutor.onStart(var1, this.activeTask);
      }

      if (this.activeTask != null && this.activeExecutor != null && this.activeTask.status == NPCTask.Status.RUNNING) {
         try {
            this.activeExecutor.onTick(var1, this.activeTask, var2);
         } catch (Exception var5) {
            DebugLog.log("[NPCFW] Executor tick error for '" + this.activeTask.type + "': " + var5.getMessage());
            PathfindingDebug.event("task-exception", var1, taskSummary(this.activeTask) + " error=" + var5.getClass().getSimpleName() + ":" + var5.getMessage());
            this.activeTask.fail();
         }
      }
   }

   public void cancelActive(IsoPlayer var1) {
      if (this.activeTask != null && this.activeExecutor != null) {
         PathfindingDebug.event("task-cancel", var1, taskSummary(this.activeTask));
         this.activeExecutor.onCancel(var1, this.activeTask);
         this.activeTask.cancel();
      }

      this.activeTask = null;
      this.activeExecutor = null;
   }

   public NPCTask getActiveTask() {
      return this.activeTask;
   }

   public boolean hasRunnableTaskFromSource(String... var1) {
      if (matchesSource(this.activeTask, var1)) {
         return true;
      } else {
         for (NPCTask var3 : this.taskQueue) {
            if (matchesSource(var3, var1)) {
               return true;
            }
         }

         return false;
      }
   }

   private static boolean matchesSource(NPCTask var0, String... var1) {
      if (var0 != null && !var0.isDone() && var1 != null) {
         String var2 = var0.getExtraString("source", "");
         if (var2.isEmpty()) {
            return false;
         } else {
            for (String var6 : var1) {
               if (var6 != null && var6.equals(var2)) {
                  return true;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   public void reset(IsoPlayer var1) {
      if (this.activeTask != null || !this.taskQueue.isEmpty()) {
         PathfindingDebug.event("task-reset", var1, "active=" + taskSummary(this.activeTask) + " queued=" + this.taskQueue.size());
      }

      this.cancelActive(var1);
      this.taskQueue.clear();
   }

   private static String taskSummary(NPCTask var0) {
      return var0 == null
         ? "task=none"
         : "task="
            + var0.type
            + " status="
            + var0.status
            + " source="
            + var0.getExtraString("source", "-")
            + " target="
            + var0.targetX
            + ","
            + var0.targetY
            + ","
            + var0.targetZ;
   }

   static {
      registerExecutor(new MoveToExecutor());
      registerExecutor(new MoveToSmartExecutor());
      registerExecutor(new NPCItemTransferExecutor());
      registerExecutor(new NPCWaterFillExecutor());
      registerExecutor(new NPCCraftRecipeExecutor());
      registerExecutor(new NPCEvolvedRecipeExecutor());
      registerExecutor(new WaitExecutor());
      registerExecutor(new AttackExecutor());
      registerExecutor(new EquipItemExecutor());
      registerExecutor(new NPCChopTreeExecutor());
   }
}
