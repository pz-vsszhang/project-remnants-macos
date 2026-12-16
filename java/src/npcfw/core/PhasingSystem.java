package npcfw.core;

import java.util.ArrayList;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.data.NPCData;
import npcfw.omni.OmniRuntime;
import npcfw.safehouse.SafehouseFarmCareJob;
import npcfw.safehouse.SafehouseFarmProductionJob;
import npcfw.safehouse.SafehouseFarmerJob;
import npcfw.safehouse.SafehouseFoodSystem;
import npcfw.safehouse.SafehouseHaulerJob;
import npcfw.safehouse.SafehouseLumberjackJob;
import npcfw.safehouse.guard.SafehouseGuardJob;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.safehouse.social.SafehouseSocialSystem;
import npcfw.tasks.NPCTask;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;
import zombie.core.utils.UpdateLimit;

public class PhasingSystem {
   private static final PhasingSystem INSTANCE = new PhasingSystem();
   private static final float PHASE_IN_RADIUS = 75.0F;
   private static final float PHASE_OUT_RADIUS = 90.0F;
   private final UpdateLimit checkLimit = new UpdateLimit(1000L);

   public static PhasingSystem getInstance() {
      return INSTANCE;
   }

   private PhasingSystem() {
   }

   public void update() {
      if (this.checkLimit.Check()) {
         ArrayList var1 = this.getLocalPlayers();
         if (!var1.isEmpty()) {
            NPCManager var2 = NPCManager.getInstance();

            for (NPCData var4 : var2.getAllNPCData()) {
               if (!var4.isDead && !OmniRuntime.handlesPhasing(var4)) {
                  IsoNPC var5 = var2.getNPC(var4.npcId);
                  boolean var6 = var5 != null;
                  boolean var7 = false;
                  if (var6) {
                     if (NPCVehicleDriver.isMetaOccupant(var5)) {
                        continue;
                     }

                     boolean var8 = NPCVehicleDriver.isOrderedVehicleOccupant(var5);
                     if (NPCPossession.isControlledCharacter(var5)) {
                        var2.syncPhasingLocation(var5, var4);
                        continue;
                     }

                     var7 = VehicleAccess.getCurrentVehicle(var5) != null;
                     if (!var7 && var8) {
                        continue;
                     }

                     var2.syncPhasingLocation(var5, var4);
                     var2.recoverIfOffMap(var5, var4);
                  }

                  float var9 = this.getClosestPlayerDistanceSq(var4.posX, var4.posY, var1);
                  if (!var6 && var9 <= 5625.0F) {
                     if (!var2.phaseIn(var4.npcId)) {
                        this.processMetaMovement(var4);
                     }
                  } else if (var6 && var9 > 8100.0F) {
                     if (!var7) {
                        SafehouseSocialSystem.pauseForDistance(var5);
                        SafehouseLeisureSystem.pauseForDistance(var5);
                        if (this.hasActiveRuntimeWork(var5)) {
                           SafehouseLumberjackJob.pauseForExternalAction(var5, "LUMBERJACK_PAUSED_DISTANCE");
                           SafehouseFarmCareJob.pauseForExternalAction(var5, "FARM_CARE_PAUSED_DISTANCE");
                           SafehouseFarmProductionJob.pauseForExternalAction(var5, "FARM_PRODUCTION_PAUSED_DISTANCE");
                           SafehouseFarmerJob.pauseForExternalAction(var5, "FARM_WATERING_PAUSED_DISTANCE");
                           SafehouseGuardJob.pauseForExternalAction(var5, "GUARD_ARMING_PAUSED_DISTANCE");
                           var5.setPhaseSuspended(true);
                           NPCDirectOrderController.pauseForDistance(var5);
                        } else {
                           var2.phaseOut(var4.npcId);
                        }
                     }
                  } else if (var6 && var5.isPhaseSuspended()) {
                     var5.setPhaseSuspended(false);
                     var2.ensureWorldReady(var5);
                  } else if (!var6) {
                     this.processMetaMovement(var4);
                  }
               }
            }
         }
      }
   }

   private boolean hasActiveRuntimeWork(IsoNPC var1) {
      if (var1 == null) {
         return false;
      } else if (var1.getNPCData() != null && var1.getNPCData().directOrder != null) {
         return true;
      } else if (!SafehouseFoodSystem.hasActiveRuntimeWork(var1)
         && !SafehouseHaulerJob.hasActiveRuntimeWork(var1)
         && !SafehouseFarmCareJob.hasActiveRuntimeWork(var1)
         && !SafehouseFarmProductionJob.hasActiveRuntimeWork(var1)
         && !SafehouseFarmerJob.hasActiveRuntimeWork(var1)
         && !SafehouseLumberjackJob.hasActiveRuntimeWork(var1)
         && !SafehouseGuardJob.hasActiveRuntimeWork(var1)
         && !SafehouseLeisureSystem.hasActiveRuntimeWork(var1)) {
         NPCTask var2 = var1.getTaskRunner() != null ? var1.getTaskRunner().getActiveTask() : null;
         if (this.isMeaningfulTask(var2)) {
            return true;
         } else {
            if (var1.getTaskRunner() != null) {
               for (NPCTask var4 : var1.getTaskRunner().getTaskQueue()) {
                  if (this.isMeaningfulTask(var4)) {
                     return true;
                  }
               }
            }

            return false;
         }
      } else {
         return true;
      }
   }

   private boolean isMeaningfulTask(NPCTask var1) {
      return var1 != null && !var1.isDone() && !"Wait".equals(var1.type);
   }

   private void processMetaMovement(NPCData var1) {
      if (var1.directOrder == null) {
         if (var1.hasMetaTarget) {
            if (!NPCPositionGuard.isUsable(var1.metaTargetX, var1.metaTargetY)) {
               var1.hasMetaTarget = false;
            } else {
               float var2 = var1.metaTargetX - var1.posX;
               float var3 = var1.metaTargetY - var1.posY;
               float var4 = var2 * var2 + var3 * var3;
               if (var4 < 1.0F) {
                  NPCPositionGuard.record(var1, var1.metaTargetX, var1.metaTargetY, var1.posZ);
                  var1.hasMetaTarget = false;
               } else {
                  float var5 = 1.5F;
                  float var6 = (float)Math.sqrt(var4);
                  float var7 = var2 / var6 * var5;
                  float var8 = var3 / var6 * var5;
                  NPCPositionGuard.record(var1, var1.posX + var7, var1.posY + var8, var1.posZ);
               }
            }
         }
      }
   }

   private ArrayList<IsoPlayer> getLocalPlayers() {
      ArrayList var1 = new ArrayList();
      if (IsoPlayer.players != null) {
         int var2 = Math.min(IsoPlayer.numPlayers, IsoPlayer.players.length);

         for (int var3 = 0; var3 < var2; var3++) {
            IsoPlayer var4 = IsoPlayer.players[var3];
            if (var4 != null) {
               var1.add(var4);
            }
         }
      }

      try {
         IsoPlayer var6 = IsoPlayer.getInstance();
         if (var6 != null && !var1.contains(var6)) {
            var1.add(var6);
         }
      } catch (Exception var5) {
      }

      return var1;
   }

   private float getClosestPlayerDistanceSq(float var1, float var2, ArrayList<IsoPlayer> var3) {
      float var4 = Float.MAX_VALUE;

      for (IsoPlayer var6 : var3) {
         float var7 = var6.getX() - var1;
         float var8 = var6.getY() - var2;
         float var9 = var7 * var7 + var8 * var8;
         if (var9 < var4) {
            var4 = var9;
         }
      }

      return var4;
   }
}
