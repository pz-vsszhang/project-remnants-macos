package npcfw.tasks;

import java.util.HashMap;
import zombie.iso.IsoMovingObject;

public class NPCTask {
   public final String type;
   public int priority;
   public boolean interruptible;
   public NPCTask.Status status;
   private float elapsedTime;
   public float targetX;
   public float targetY;
   public float targetZ;
   public IsoMovingObject targetObject;
   public String itemType;
   public float duration;
   public HashMap<String, Object> extras;

   public NPCTask(String var1) {
      this.type = var1;
      this.status = NPCTask.Status.PENDING;
      this.priority = 0;
      this.interruptible = true;
      this.elapsedTime = 0.0F;
   }

   public NPCTask(String var1, float var2, float var3, float var4) {
      this(var1);
      this.targetX = var2;
      this.targetY = var3;
      this.targetZ = var4;
   }

   public NPCTask setTarget(IsoMovingObject var1) {
      this.targetObject = var1;
      return this;
   }

   public NPCTask setTargetPos(float var1, float var2, float var3) {
      this.targetX = var1;
      this.targetY = var2;
      this.targetZ = var3;
      return this;
   }

   public NPCTask setItemType(String var1) {
      this.itemType = var1;
      return this;
   }

   public NPCTask setDuration(float var1) {
      this.duration = var1;
      return this;
   }

   public NPCTask setPriority(int var1) {
      this.priority = var1;
      return this;
   }

   public NPCTask setInterruptible(boolean var1) {
      this.interruptible = var1;
      return this;
   }

   public NPCTask setInteractionTarget(boolean var1) {
      NPCMoveTargets.markInteractionTarget(this, var1);
      return this;
   }

   public NPCTask setExtra(String var1, Object var2) {
      if (this.extras == null) {
         this.extras = new HashMap<>();
      }

      this.extras.put(var1, var2);
      return this;
   }

   public void start() {
      this.status = NPCTask.Status.RUNNING;
      this.elapsedTime = 0.0F;
   }

   public void tick(float var1) {
      this.elapsedTime += var1;
   }

   public void complete() {
      this.status = NPCTask.Status.COMPLETED;
   }

   public void fail() {
      this.status = NPCTask.Status.FAILED;
   }

   public void cancel() {
      this.status = NPCTask.Status.CANCELLED;
   }

   public boolean isActive() {
      return this.status == NPCTask.Status.PENDING || this.status == NPCTask.Status.RUNNING;
   }

   public boolean isDone() {
      return this.status == NPCTask.Status.COMPLETED || this.status == NPCTask.Status.FAILED || this.status == NPCTask.Status.CANCELLED;
   }

   public float getElapsedTime() {
      return this.elapsedTime;
   }

   public Object getExtra(String var1) {
      return this.extras != null ? this.extras.get(var1) : null;
   }

   public String getExtraString(String var1, String var2) {
      Object var3 = this.getExtra(var1);
      return var3 instanceof String ? (String)var3 : var2;
   }

   @Override
   public String toString() {
      return "NPCTask{" + this.type + ", status=" + this.status + "}";
   }

   public static enum Status {
      PENDING,
      RUNNING,
      COMPLETED,
      FAILED,
      CANCELLED;
   }
}
