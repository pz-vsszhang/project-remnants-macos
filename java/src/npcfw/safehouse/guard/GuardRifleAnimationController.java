package npcfw.safehouse.guard;

import npcfw.core.IsoNPC;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.WeaponType;

public final class GuardRifleAnimationController {
   public static final String ANIMATION_VARIABLE = "NPCFWGuardRifleAnim";
   private static final String BB_RUNTIME = "safehouse.guard.rifleAnimationRuntime";
   private static final String BB_RESUME_INDEX = "safehouse.guard.rifleAnimationResumeIndex";
   private static final long POSE_TRANSITION_MS = 1750L;
   private static final long LOOK_TRANSITION_MS = 2200L;
   private static final long LOOK_HOLD_MS = 1800L;
   private static final long READY_HOLD_MS = 8000L;
   private static final long SHOULDER_SETTLE_MS = 1400L;
   private static final long IDLE_VARIANCE_MS = 900L;
   private static final long TRACK_DIAGNOSTIC_DELAY_MS = 750L;
   private static final GuardRifleAnimationController.Step[] SEQUENCE = new GuardRifleAnimationController.Step[]{
      step("idle_01", 8000L, true, true),
      step("idle_trans_01_to_02", 1750L, false, true),
      step("idle_02", 1400L, true, true),
      step("look_left_02", 2200L, false, false),
      step("look_left_idle_02", 1800L, true, false),
      step("look_left_return_02", 2200L, false, false),
      step("idle_02", 1400L, true, true),
      step("idle_trans_02_to_01", 1750L, false, true),
      step("idle_01", 8000L, true, true),
      step("idle_trans_01_to_02", 1750L, false, true),
      step("idle_02", 1400L, true, true),
      step("look_right_02", 2200L, false, false),
      step("look_right_idle_02", 1800L, true, false),
      step("look_right_return_02", 2200L, false, false),
      step("idle_02", 1400L, true, true),
      step("idle_trans_02_to_01", 1750L, false, true)
   };

   private GuardRifleAnimationController() {
   }

   public static void tickAtPost(IsoNPC var0, long var1) {
      if (!hasEquippedRifle(var0)) {
         clear(var0);
      } else {
         GuardRifleAnimationController.RuntimeState var3 = runtime(var0);
         if (var3 != null && var3.patrolScan) {
            var0.getBlackboard().remove("safehouse.guard.rifleAnimationRuntime");

            try {
               var0.clearVariable("NPCFWGuardRifleAnim");
            } catch (Throwable var5) {
            }

            var3 = null;
         }

         if (var3 == null) {
            int var4 = takeStartIndex(var0);
            var3 = new GuardRifleAnimationController.RuntimeState(var4);
            var3.nextStepAt = var1 + durationFor(var0, var3);
            var3.trackDiagnosticAt = var1 + 750L;
            var0.getBlackboard().set("safehouse.guard.rifleAnimationRuntime", var3);
            DebugLog.log(
               "[NPCFW] Guard rifle animation started for " + ownerKey(var0) + " clip=" + SEQUENCE[var4].variableValue + " weapon=" + equippedWeaponType(var0)
            );
         } else if (var1 >= var3.nextStepAt) {
            var3.index = (var3.index + 1) % SEQUENCE.length;
            var3.nextStepAt = var1 + durationFor(var0, var3);
         }

         var0.setVariable("NPCFWGuardRifleAnim", SEQUENCE[var3.index].variableValue);
         logSelectedTrackOnce(var0, var3, var1);
      }
   }

   public static boolean tickPatrolPause(IsoNPC var0, long var1, boolean var3) {
      if (!hasEquippedRifle(var0)) {
         clear(var0);
         return true;
      } else {
         int var4 = var3 ? 9 : 1;
         int var5 = var3 ? 15 : 7;
         GuardRifleAnimationController.RuntimeState var6 = runtime(var0);
         if (var6 == null || !var6.patrolScan || var6.patrolLookRight != var3) {
            var6 = new GuardRifleAnimationController.RuntimeState(var4);
            var6.patrolScan = true;
            var6.patrolLookRight = var3;
            var6.terminalIndex = var5;
            var6.nextStepAt = var1 + durationFor(var0, var6);
            var6.trackDiagnosticAt = var1 + 750L;
            var0.getBlackboard().set("safehouse.guard.rifleAnimationRuntime", var6);
         } else if (var1 >= var6.nextStepAt) {
            if (var6.index == var6.terminalIndex) {
               var0.getBlackboard().remove("safehouse.guard.rifleAnimationRuntime");

               try {
                  var0.clearVariable("NPCFWGuardRifleAnim");
               } catch (Throwable var8) {
               }

               return true;
            }

            var6.index++;
            var6.nextStepAt = var1 + durationFor(var0, var6);
         }

         var0.setVariable("NPCFWGuardRifleAnim", SEQUENCE[var6.index].variableValue);
         logSelectedTrackOnce(var0, var6, var1);
         return false;
      }
   }

   public static boolean canReposition(IsoNPC var0) {
      GuardRifleAnimationController.RuntimeState var1 = runtime(var0);
      return var1 != null && !var1.patrolScan && SEQUENCE[var1.index].centeredPose;
   }

   public static void clear(IsoNPC var0) {
      if (var0 != null) {
         GuardRifleAnimationController.RuntimeState var1 = runtime(var0);
         if (var1 != null && !var1.patrolScan) {
            var0.getBlackboard().set("safehouse.guard.rifleAnimationResumeIndex", var1.index);
         }

         var0.getBlackboard().remove("safehouse.guard.rifleAnimationRuntime");

         try {
            var0.clearVariable("NPCFWGuardRifleAnim");
         } catch (Throwable var3) {
         }
      }
   }

   static boolean hasEquippedRifle(IsoNPC var0) {
      if (var0 == null) {
         return false;
      } else {
         InventoryItem var1 = var0.getPrimaryHandItem();
         if (!(var1 instanceof HandWeapon)) {
            return false;
         } else {
            HandWeapon var2 = (HandWeapon)var1;
            if (!var2.isRanged()) {
               return false;
            } else {
               try {
                  return "firearm".equalsIgnoreCase(WeaponType.getWeaponType(var2).getType());
               } catch (Throwable var4) {
                  return var2.isTwoHandWeapon() || var2.isRequiresEquippedBothHands();
               }
            }
         }
      }
   }

   private static GuardRifleAnimationController.RuntimeState runtime(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.guard.rifleAnimationRuntime") : null;
      return var1 instanceof GuardRifleAnimationController.RuntimeState ? (GuardRifleAnimationController.RuntimeState)var1 : null;
   }

   private static int initialIndex(IsoNPC var0) {
      String var1 = var0 != null && var0.getNPCId() != null ? var0.getNPCId() : "";
      return (var1.hashCode() & 1) == 0 ? 0 : 8;
   }

   private static int takeStartIndex(IsoNPC var0) {
      Object var1 = var0 != null ? var0.getBlackboard().get("safehouse.guard.rifleAnimationResumeIndex") : null;
      if (var0 != null) {
         var0.getBlackboard().remove("safehouse.guard.rifleAnimationResumeIndex");
      }

      if (var1 instanceof Number) {
         int var2 = ((Number)var1).intValue();
         if (var2 >= 0 && var2 < SEQUENCE.length) {
            return var2;
         }
      }

      return initialIndex(var0);
   }

   private static long durationFor(IsoNPC var0, GuardRifleAnimationController.RuntimeState var1) {
      GuardRifleAnimationController.Step var2 = SEQUENCE[var1.index];
      if (!var2.variableHold) {
         return var2.durationMs;
      } else {
         String var3 = var0 != null && var0.getNPCId() != null ? var0.getNPCId() : "";
         long var4 = var3.hashCode() * 31L + var1.index * 977L;
         long var6 = Math.abs(var4 % 900L);
         return var2.durationMs + var6;
      }
   }

   private static GuardRifleAnimationController.Step step(String var0, long var1, boolean var3, boolean var4) {
      return new GuardRifleAnimationController.Step(var0, var1, var3, var4);
   }

   private static void logSelectedTrackOnce(IsoNPC var0, GuardRifleAnimationController.RuntimeState var1, long var2) {
      if (!var1.trackDiagnosticLogged && var2 >= var1.trackDiagnosticAt) {
         var1.trackDiagnosticLogged = true;
         StringBuilder var4 = new StringBuilder();

         try {
            for (int var5 = 0; var5 < 3; var5++) {
               for (int var6 = 0; var6 < 6; var6++) {
                  String var7 = var0.dbgGetAnimTrackName(var5, var6);
                  if (var7 != null && !var7.isEmpty()) {
                     if (var4.length() > 0) {
                        var4.append(',');
                     }

                     var4.append(var5).append(':').append(var7);
                  }
               }
            }
         } catch (Throwable var8) {
         }

         DebugLog.log(
            "[NPCFW] Guard rifle animation tracks for "
               + ownerKey(var0)
               + " variable="
               + SEQUENCE[var1.index].variableValue
               + " tracks="
               + (var4.length() > 0 ? var4 : "none")
         );
      }
   }

   private static String equippedWeaponType(IsoNPC var0) {
      InventoryItem var1 = var0 != null ? var0.getPrimaryHandItem() : null;
      return var1 != null ? var1.getFullType() : "none";
   }

   private static String ownerKey(IsoNPC var0) {
      return var0 != null && var0.getNPCId() != null ? var0.getNPCId() : "";
   }

   private static final class RuntimeState {
      private int index;
      private long nextStepAt;
      private long trackDiagnosticAt;
      private boolean trackDiagnosticLogged;
      private boolean patrolScan;
      private boolean patrolLookRight;
      private int terminalIndex = -1;

      private RuntimeState(int var1) {
         this.index = var1;
      }
   }

   private static final class Step {
      private final String variableValue;
      private final long durationMs;
      private final boolean variableHold;
      private final boolean centeredPose;

      private Step(String var1, long var2, boolean var4, boolean var5) {
         this.variableValue = var1;
         this.durationMs = var2;
         this.variableHold = var4;
         this.centeredPose = var5;
      }
   }
}
