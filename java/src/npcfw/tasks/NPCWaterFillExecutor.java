package npcfw.tasks;

import npcfw.core.IsoNPC;
import npcfw.inventory.NPCContainerAccess;
import npcfw.safehouse.SafehouseWaterSourceAccess;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.IsoPlayer;
import zombie.characters.CharacterTimedActions.BaseAction;
import zombie.debug.DebugLog;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoObject;

public class NPCWaterFillExecutor implements NPCTaskExecutor {
   public static final String TASK_TYPE = "FillWater";
   private static final String KEY_ITEM = "fill.item";
   private static final String KEY_SOURCE = "fill.source";
   private static final String KEY_AMOUNT = "fill.amount";
   private static final String KEY_STARTED = "fill.started";
   private static final String KEY_SOUND = "fill.sound";
   private static final String KEY_ACTION = "fill.action";
   private static final float MIN_DURATION = 0.75F;
   private static final float ACTION_TICKS_PER_SECOND = 60.0F;

   @Override
   public String getTaskType() {
      return "FillWater";
   }

   public static NPCTask fill(InventoryItem var0, IsoObject var1, float var2) {
      NPCTask var3 = new NPCTask("FillWater");
      var3.setExtra("fill.item", var0);
      var3.setExtra("fill.source", var1);
      var3.setExtra("fill.amount", Math.max(0.01F, var2));
      var3.duration = Math.max(0.75F, 0.5F + Math.max(0.01F, var2) * 1.65F);
      return var3;
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      if (!this.isValid(var1, var2)) {
         var2.fail();
      } else {
         this.startPresentation(var1, var2);
      }
   }

   @Override
   public void onTick(IsoPlayer var1, NPCTask var2, float var3) {
      var2.tick(var3);
      if (!var2.isDone()) {
         if (!this.isValid(var1, var2)) {
            var2.fail();
            this.cleanup(var1, var2, false);
         } else {
            NPCMovementUtil.stopMovement(var1, true);

            try {
               var1.setPerformingAnAction(true);
            } catch (Throwable var5) {
            }

            this.faceSource(var1, this.source(var2));
            this.updateJobDelta(var1, var2);
            if (this.isActionComplete(var2)) {
               if (this.performFill(var1, var2)) {
                  var2.complete();
                  this.cleanup(var1, var2, true);
               } else {
                  var2.fail();
                  this.cleanup(var1, var2, false);
               }
            }
         }
      }
   }

   @Override
   public void onCancel(IsoPlayer var1, NPCTask var2) {
      this.cleanup(var1, var2, false);
   }

   private boolean isValid(IsoPlayer var1, NPCTask var2) {
      if (var1 != null && var1.getInventory() != null && var2 != null) {
         InventoryItem var3 = this.item(var2);
         IsoObject var4 = this.source(var2);
         if (var3 != null && var4 != null && var3.getContainer() == var1.getInventory()) {
            FluidContainer var5 = var3.getFluidContainer();
            if (var5 == null || var5.isFull()) {
               return false;
            } else if (!SafehouseWaterSourceAccess.isUsableWaterSource(var4)) {
               return false;
            } else {
               try {
                  if (!var4.canTransferFluidTo(var5)) {
                     return false;
                  }
               } catch (Throwable var7) {
                  return false;
               }

               return NPCContainerAccess.canReachObject(var1, var4);
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private boolean performFill(IsoPlayer var1, NPCTask var2) {
      InventoryItem var3 = this.item(var2);
      IsoObject var4 = this.source(var2);
      if (var3 != null && var4 != null && var3.getFluidContainer() != null) {
         try {
            FluidContainer var5 = var3.getFluidContainer();
            float var6 = var5.getAmount();
            float var7 = var4.transferFluidTo(var5, this.amount(var2));
            var3.syncItemFields();
            ItemContainer var8 = var3.getContainer();
            if (var8 != null) {
               var8.setDrawDirty(true);
            }

            return var7 > 0.0F || var5.getAmount() > var6;
         } catch (Throwable var9) {
            DebugLog.log("[NPCFW] FillWater failed: " + var9.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   private void startPresentation(IsoPlayer var1, NPCTask var2) {
      if (!Boolean.TRUE.equals(var2.getExtra("fill.started"))) {
         var2.setExtra("fill.started", true);
         NPCMovementUtil.stopMovement(var1, true);
         InventoryItem var3 = this.item(var2);
         IsoObject var4 = this.source(var2);
         this.faceSource(var1, var4);
         if (var3 != null) {
            var3.setBeingFilled(true);
            var3.setJobType("Fill " + var3.getName());
            var3.setJobDelta(0.0F);
         }

         try {
            BaseAction var5 = new BaseAction(var1);
            var5.maxTime = this.actionTicks(var2);
            var5.stopOnWalk = true;
            var5.stopOnRun = true;
            var5.stopOnAim = true;
            var5.forceProgressBar = true;
            var5.setUseProgressBar(true);
            var5.setBlockMovementEtc(true);
            var5.setLoopedAction(true);
            var1.StartAction(var5);
            var5.setActionAnim("fill_container_tap");
            if (var3 != null) {
               var5.setAnimVariable("PourType", var3.getPourType());

               try {
                  var5.setOverrideHandModelsString(var3.getStaticModel(), null);
               } catch (Throwable var9) {
               }
            }

            try {
               var1.reportEvent("EventTakeWater");
            } catch (Throwable var8) {
            }

            try {
               var1.setPerformingAnAction(true);
            } catch (Throwable var7) {
            }

            var2.setExtra("fill.action", var5);
         } catch (Throwable var10) {
            DebugLog.log("[NPCFW] FillWater action start failed: " + var10.getMessage());
         }

         this.playStartSound(var1, var2);
      }
   }

   private void playStartSound(IsoPlayer var1, NPCTask var2) {
      InventoryItem var3 = this.item(var2);
      String var4 = null;

      try {
         if (var3 != null) {
            var4 = var3.getFillFromTapSound();
         }
      } catch (Throwable var8) {
      }

      if (var4 == null || var4.isEmpty()) {
         var4 = "GetWaterFromTap";
      }

      try {
         long var5 = var1.getEmitter().playSound(var4);
         var2.setExtra("fill.sound", var5);
      } catch (Throwable var7) {
      }
   }

   private boolean isActionComplete(NPCTask var1) {
      BaseAction var2 = this.action(var1);

      try {
         if (var2 != null && var2.finished()) {
            return true;
         }
      } catch (Throwable var4) {
      }

      return var1.getElapsedTime() >= Math.max(0.75F, var1.duration);
   }

   private void updateJobDelta(IsoPlayer var1, NPCTask var2) {
      InventoryItem var3 = this.item(var2);
      if (var3 != null) {
         float var4 = Math.max(0.75F, var2.duration);
         float var5 = Math.min(1.0F, var2.getElapsedTime() / var4);
         var3.setJobDelta(var5);
         var3.setJobType("Fill " + var3.getName());
         if (var1 instanceof IsoNPC && ((IsoNPC)var1).getNPCData() != null) {
            ((IsoNPC)var1).getNPCData().currentSafehouseTask = "FILL_WATER " + Math.round(var5 * 100.0F) + "%";
         }
      }
   }

   private void cleanup(IsoPlayer var1, NPCTask var2, boolean var3) {
      InventoryItem var4 = this.item(var2);
      if (var4 != null) {
         var4.setBeingFilled(false);
         var4.setJobDelta(0.0F);
      }

      Object var5 = var2 != null ? var2.getExtra("fill.sound") : null;
      if (var5 instanceof Number) {
         try {
            var1.getEmitter().stopSound(((Number)var5).longValue());
         } catch (Throwable var13) {
         }
      }

      BaseAction var6 = this.action(var2);
      if (var6 != null) {
         try {
            if (var3) {
               var6.forceComplete();
            } else {
               var6.forceStop();
            }
         } catch (Throwable var12) {
         }

         try {
            var6.setLoopedAction(false);
         } catch (Throwable var11) {
         }

         try {
            var6.stopTimedActionAnim();
         } catch (Throwable var10) {
         }
      } else {
         try {
            var1.StopTimedActionAnim();
         } catch (Throwable var9) {
         }
      }

      try {
         var1.setPerformingAnAction(false);
      } catch (Throwable var8) {
      }

      NPCMovementUtil.stopMovement(var1, true);
   }

   private void faceSource(IsoPlayer var1, IsoObject var2) {
      if (var1 != null && var2 != null) {
         try {
            var1.faceThisObject(var2);
         } catch (Throwable var7) {
            if (var2.getSquare() != null) {
               float var3 = var2.getSquare().getX() + 0.5F - var1.getX();
               float var4 = var2.getSquare().getY() + 0.5F - var1.getY();
               if (!(var3 * var3 + var4 * var4 <= 0.001F)) {
                  try {
                     var1.setDirectionAngle((float)Math.toDegrees(Math.atan2(var4, var3)));
                  } catch (Throwable var6) {
                  }
               }
            }
         }
      }
   }

   private int actionTicks(NPCTask var1) {
      return Math.max(1, Math.round(Math.max(0.75F, var1.duration) * 60.0F));
   }

   private InventoryItem item(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("fill.item") : null;
      return var2 instanceof InventoryItem ? (InventoryItem)var2 : null;
   }

   private IsoObject source(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("fill.source") : null;
      return var2 instanceof IsoObject ? (IsoObject)var2 : null;
   }

   private float amount(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("fill.amount") : null;
      return var2 instanceof Number ? ((Number)var2).floatValue() : 0.0F;
   }

   private BaseAction action(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("fill.action") : null;
      return var2 instanceof BaseAction ? (BaseAction)var2 : null;
   }
}
