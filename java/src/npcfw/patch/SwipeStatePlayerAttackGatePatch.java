package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.RangedFireControl;
import npcfw.core.IsoNPC;
import npcfw.core.NPCPossession;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import zombie.CombatManager;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.inventory.types.HandWeapon;

public final class SwipeStatePlayerAttackGatePatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/ai/states/SwipeStatePlayer";
   private static final String DIRECT_RANGED_SHOT = "NPCFWDirectRangedShot";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (var2 != null && "zombie/ai/states/SwipeStatePlayer".equals(var2)) {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 2) {
               @Override
               protected String getCommonSuperClass(String var1, String var2x) {
                  return "java/lang/Object";
               }
            };
            SwipeStatePlayerAttackGatePatch.PatchClassVisitor var8 = new SwipeStatePlayerAttackGatePatch.PatchClassVisitor(var7);
            var6.accept(var8, 0);
            System.out.println("[NPCFW] SwipeStatePlayer combat gates patched count=" + var8.patched);
            return var7.toByteArray();
         } catch (Throwable var9) {
            System.out.println("[NPCFW] SwipeStatePlayer AttackCollision gate patch FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      } else {
         return null;
      }
   }

   public static boolean shouldRunAttackCollision(IsoGameCharacter var0) {
      try {
         if (IsoPlayer.isLocalPlayer(var0) && (!(var0 instanceof IsoPlayer) || !CombatTactics.autonomous((IsoPlayer)var0))) {
            var0.clearVariable("NPCFWDirectRangedShot");
            return true;
         }

         if (var0 instanceof IsoNPC && ((IsoNPC)var0).isAttackCollisionCancelled()) {
            var0.clearVariable("NPCFWDirectRangedShot");
            return false;
         }

         if (var0.getVariableBoolean("NPCFWDirectRangedShot")) {
            HandWeapon var1 = CombatManager.getInstance().getWeapon(var0);
            if (var1 != null && var1.isRanged()) {
               return false;
            }

            var0.clearVariable("NPCFWDirectRangedShot");
         }

         if (var0 instanceof IsoNPC || var0 instanceof IsoPlayer && NPCPossession.isAIControlledOriginal((IsoPlayer)var0)) {
            HandWeapon var3 = CombatManager.getInstance().getWeapon(var0);
            if (var3 != null && var3.isRanged()) {
               return RangedFireControl.claim((IsoPlayer)var0, var3);
            }
         }

         if (var0 instanceof IsoNPC) {
            return true;
         }

         if (var0 instanceof IsoPlayer) {
            return NPCPossession.isAIControlledOriginal((IsoPlayer)var0);
         }
      } catch (Throwable var2) {
      }

      return false;
   }

   public static boolean shouldAllowNpcStomp(IsoGameCharacter var0, boolean var1) {
      if (var1 && var0 != null) {
         try {
            if (var0 instanceof IsoNPC) {
               try {
                  IsoNPC var2 = (IsoNPC)var0;
                  return !var2.isPossessed() && !var2.isAttackCollisionCancelled();
               } catch (Throwable var3) {
                  return true;
               }
            }

            if (var0 instanceof IsoPlayer) {
               return NPCPossession.isAIControlledOriginal((IsoPlayer)var0);
            }
         } catch (Throwable var4) {
         }

         return false;
      } else {
         return false;
      }
   }

   private static final class PatchClassVisitor extends ClassVisitor {
      int patched = 0;

      PatchClassVisitor(ClassVisitor var1) {
         super(589824, var1);
      }

      @Override
      public MethodVisitor visitMethod(int var1, String var2, String var3, String var4, String[] var5) {
         MethodVisitor var6 = super.visitMethod(var1, var2, var3, var4, var5);
         if ("OnAnimEvent_AttackCollisionCheck".equals(var2) && "(Lzombie/characters/IsoGameCharacter;Lzombie/AttackType;)V".equals(var3)) {
            return new MethodVisitor(589824, var6) {
               @Override
               public void visitInsn(int var1) {
                  if (var1 == 177) {
                     super.visitVarInsn(25, 1);
                     super.visitMethodInsn(184, "npcfw/ai/combat/RangedFireControl", "collisionFinished", "(Lzombie/characters/IsoGameCharacter;)V", false);
                  }

                  super.visitInsn(var1);
               }

               @Override
               public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                  if (var1 == 184
                     && "zombie/characters/IsoPlayer".equals(var2x)
                     && "isLocalPlayer".equals(var3x)
                     && "(Lzombie/characters/IsoGameCharacter;)Z".equals(var4x)) {
                     super.visitMethodInsn(
                        184, "npcfw/patch/SwipeStatePlayerAttackGatePatch", "shouldRunAttackCollision", "(Lzombie/characters/IsoGameCharacter;)Z", false
                     );
                     PatchClassVisitor.this.patched++;
                  } else {
                     super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
                  }
               }
            };
         } else {
            return "isStompingDisabled".equals(var2) && "(Lzombie/characters/IsoGameCharacter;Z)Z".equals(var3)
               ? new MethodVisitor(589824, var6) {
                  @Override
                  public void visitCode() {
                     super.visitCode();
                     Label var1x = new Label();
                     super.visitVarInsn(25, 0);
                     super.visitVarInsn(21, 1);
                     super.visitMethodInsn(
                        184, "npcfw/patch/SwipeStatePlayerAttackGatePatch", "shouldAllowNpcStomp", "(Lzombie/characters/IsoGameCharacter;Z)Z", false
                     );
                     super.visitJumpInsn(153, var1x);
                     super.visitInsn(3);
                     super.visitInsn(172);
                     super.visitLabel(var1x);
                     PatchClassVisitor.this.patched++;
                  }
               }
               : var6;
         }
      }
   }
}
