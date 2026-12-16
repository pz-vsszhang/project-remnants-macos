package npcfw.tasks;

import npcfw.core.IsoNPC;
import npcfw.nav.NavGrid;
import npcfw.utils.NPCMovementUtil;
import zombie.characters.CharacterActionAnims;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.characters.BodyDamage.Metabolics;
import zombie.characters.CharacterTimedActions.BaseAction;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoGridSquare;
import zombie.iso.objects.IsoTree;
import zombie.scripting.objects.CharacterProfession;
import zombie.scripting.objects.ItemTag;

public final class NPCChopTreeExecutor implements NPCTaskExecutor {
   public static final String TASK_TYPE = "ChopTree";
   private static final String KEY_TREE = "chop.tree";
   private static final String KEY_AXE = "chop.axe";
   private static final String KEY_ACTION = "chop.action";
   private static final String KEY_START_HEALTH = "chop.startHealth";
   private static final String KEY_NEXT_HIT = "chop.nextHit";
   private static final float HIT_INTERVAL_SEC = 1.5F;

   public static NPCTask chop(IsoTree var0, HandWeapon var1) {
      return new NPCTask("ChopTree").setExtra("chop.tree", var0).setExtra("chop.axe", var1);
   }

   @Override
   public String getTaskType() {
      return "ChopTree";
   }

   @Override
   public void onStart(IsoPlayer var1, NPCTask var2) {
      IsoTree var3 = this.tree(var2);
      HandWeapon var4 = this.axe(var2);
      if (!this.isValid(var1, var3, var4)) {
         var2.fail();
      } else {
         try {
            var1.faceThisObject(var3);
            NPCMovementUtil.stopMovement(var1, true);
            if (var1.isTimedActionInstant()) {
               var3.setHealth(1);
            }

            BaseAction var5 = new BaseAction(var1);
            var5.maxTime = Integer.MAX_VALUE;
            var5.stopOnWalk = true;
            var5.stopOnRun = true;
            var5.stopOnAim = false;
            var5.forceProgressBar = true;
            var5.setUseProgressBar(true);
            var5.setBlockMovementEtc(true);
            var5.setLoopedAction(true);
            var1.StartAction(var5);
            var5.setActionAnim(CharacterActionAnims.Chop_tree.toString());
            var5.setOverrideHandModels(var4, null);
            var4.setJobType("Chop Tree");
            var4.setJobDelta(0.0F);

            try {
               var1.setPerformingAnAction(true);
            } catch (Throwable var7) {
            }

            var2.setExtra("chop.action", var5);
            var2.setExtra("chop.startHealth", var3.getHealth());
            var2.setExtra("chop.nextHit", 1.5F);
         } catch (Throwable var8) {
            DebugLog.log("[NPCFW] ChopTree start failed: " + var8.getMessage());
            this.cleanup(var1, var2, false);
            var2.fail();
         }
      }
   }

   @Override
   public void onTick(IsoPlayer var1, NPCTask var2, float var3) {
      var2.tick(var3);
      if (!var2.isDone()) {
         IsoTree var4 = this.tree(var2);
         HandWeapon var5 = this.axe(var2);
         if (this.isValid(var1, var4, var5) && this.isBesideTree(var1, var4)) {
            NPCMovementUtil.stopMovement(var1, true);
            var1.faceThisObject(var4);

            try {
               var1.setPerformingAnAction(true);
            } catch (Throwable var9) {
            }

            try {
               var1.setMetabolicTarget(Metabolics.ForestryAxe);
            } catch (Throwable var8) {
            }

            this.updateProgress(var1, var4, var5, var2);
            float var6 = this.number(var2.getExtra("chop.nextHit"), 1.5F);
            if (!(var2.getElapsedTime() < var6)) {
               var2.setExtra("chop.nextHit", var6 + 1.5F);

               try {
                  var4.WeaponHit(var1, var5);
                  float var7 = var1.getDescriptor() != null && var1.getDescriptor().isCharacterProfession(CharacterProfession.LUMBERJACK) ? 0.5F : 1.0F;
                  var1.addCombatMuscleStrain(var5, 1, var7);
                  this.useEndurance(var1, var5);
               } catch (Throwable var10) {
                  DebugLog.log("[NPCFW] ChopTree hit failed: " + var10.getMessage());
                  this.cleanup(var1, var2, false);
                  var2.fail();
                  return;
               }

               if (!this.treeExists(var4)) {
                  this.updateProgress(var1, var4, var5, var2);
                  this.cleanup(var1, var2, true);
                  var2.complete();
               } else if (var5.isBroken()) {
                  this.cleanup(var1, var2, false);
                  var2.fail();
               }
            }
         } else {
            this.cleanup(var1, var2, false);
            var2.fail();
         }
      }
   }

   @Override
   public void onCancel(IsoPlayer var1, NPCTask var2) {
      this.cleanup(var1, var2, false);
   }

   private boolean isValid(IsoPlayer var1, IsoTree var2, HandWeapon var3) {
      if (var1 == null || var2 == null || var3 == null) {
         return false;
      } else if (!this.treeExists(var2) || var3.isBroken() || !var3.hasTag(ItemTag.CHOP_TREE)) {
         return false;
      } else if (!this.isCarriedBy(var1, var3)) {
         return false;
      } else {
         try {
            return var1.isEnduranceSufficientForAction();
         } catch (Throwable var5) {
            return true;
         }
      }
   }

   private boolean isBesideTree(IsoPlayer var1, IsoTree var2) {
      IsoGridSquare var3 = var2 != null ? var2.getSquare() : null;
      if (var1 != null && var3 != null) {
         int var4 = Math.abs((int)Math.floor(var1.getX()) - var3.getX());
         int var5 = Math.abs((int)Math.floor(var1.getY()) - var3.getY());
         int var6 = Math.abs(NavGrid.levelOf(var1) - var3.getZ());
         return var6 == 0 && var4 + var5 == 1;
      } else {
         return false;
      }
   }

   private boolean treeExists(IsoTree var1) {
      return var1 != null && var1.getObjectIndex() >= 0 && var1.getSquare() != null ? var1.getSquare().getTree() == var1 : false;
   }

   private boolean isCarriedBy(IsoPlayer var1, InventoryItem var2) {
      if (var1 != null && var1.getInventory() != null && var2 != null) {
         ItemContainer var3 = var2.getContainer();
         if (var3 == null) {
            return false;
         } else {
            try {
               return var3.getOutermostContainer() == var1.getInventory();
            } catch (Throwable var5) {
               return var3 == var1.getInventory();
            }
         }
      } else {
         return false;
      }
   }

   private void useEndurance(IsoPlayer var1, HandWeapon var2) {
      if (var2.isUseEndurance()) {
         float var3 = var2.getWeight() * var2.getFatigueMod(var1) * var1.getFatigueMod() * var2.getEnduranceMod() * 0.1F * 0.041F;
         if (var2.isTwoHandWeapon() && var1.getSecondaryHandItem() != var2) {
            var3 += var2.getWeight() / 1.5F / 10.0F / 20.0F;
         }

         var1.getStats().remove(CharacterStat.ENDURANCE, var3);
      }
   }

   private void updateProgress(IsoPlayer var1, IsoTree var2, HandWeapon var3, NPCTask var4) {
      int var5 = Math.max(1, Math.round(this.number(var4.getExtra("chop.startHealth"), 1.0F)));
      int var6 = this.treeExists(var2) ? Math.max(0, var2.getHealth()) : 0;
      float var7 = Math.min(1.0F, Math.max(0.0F, (float)(var5 - var6) / var5));
      var3.setJobDelta(var7);
      if (var1 instanceof IsoNPC && ((IsoNPC)var1).getNPCData() != null) {
         ((IsoNPC)var1).getNPCData().currentSafehouseTask = "CHOPPING_TREE " + Math.round(var7 * 100.0F) + "%";
      }
   }

   private void cleanup(IsoPlayer var1, NPCTask var2, boolean var3) {
      HandWeapon var4 = this.axe(var2);
      if (var4 != null) {
         var4.setJobDelta(0.0F);
      }

      BaseAction var5 = this.action(var2);
      if (var5 != null) {
         try {
            if (var3) {
               var5.forceComplete();
            } else {
               var5.forceStop();
            }
         } catch (Throwable var11) {
         }

         try {
            var5.setLoopedAction(false);
         } catch (Throwable var10) {
         }

         try {
            var5.stopTimedActionAnim();
         } catch (Throwable var9) {
         }
      } else if (var1 != null) {
         try {
            var1.StopTimedActionAnim();
         } catch (Throwable var8) {
         }
      }

      if (var1 != null) {
         try {
            var1.setPerformingAnAction(false);
         } catch (Throwable var7) {
         }

         NPCMovementUtil.stopMovement(var1, true);
      }
   }

   private IsoTree tree(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("chop.tree") : null;
      return var2 instanceof IsoTree ? (IsoTree)var2 : null;
   }

   private HandWeapon axe(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("chop.axe") : null;
      return var2 instanceof HandWeapon ? (HandWeapon)var2 : null;
   }

   private BaseAction action(NPCTask var1) {
      Object var2 = var1 != null ? var1.getExtra("chop.action") : null;
      return var2 instanceof BaseAction ? (BaseAction)var2 : null;
   }

   private float number(Object var1, float var2) {
      return var1 instanceof Number ? ((Number)var1).floatValue() : var2;
   }
}
