package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public class BallisticsControllerPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/core/physics/BallisticsController";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if ("zombie/characters/IsoGameCharacter".equals(var2)) {
         return this.patchModelCulling(var5);
      } else if (var2 != null && var2.equals("zombie/core/physics/BallisticsController")) {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 2) {
               @Override
               protected String getCommonSuperClass(String var1, String var2x) {
                  return "java/lang/Object";
               }
            };
            var6.accept(
               new ClassVisitor(589824, var7) {
                  @Override
                  public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                     MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                     if ("update".equals(var2x) && "()V".equals(var3x)) {
                        return new BallisticsControllerPatch.UpdatePatchVisitor(var6x);
                     } else {
                        return "updateAimingVector".equals(var2x)
                           ? new MethodVisitor(589824, var6x) {
                              @Override
                              public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                                 super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
                                 if (var2x.equals("zombie/core/physics/BallisticsController") && var3x.equals("hasBallisticsTarget") && var4x.equals("()Z")) {
                                    this.character();
                                    super.visitMethodInsn(
                                       184, "npcfw/ai/combat/NPCVirtualAim", "hasBallisticsAim", "(ZLzombie/characters/IsoGameCharacter;)Z", false
                                    );
                                 }
                              }

                              @Override
                              public void visitFieldInsn(int var1, String var2x, String var3x, String var4x) {
                                 super.visitFieldInsn(var1, var2x, var3x, var4x);
                                 if (var1 == 180 && var2x.equals("zombie/core/physics/BallisticsController") && var3x.equals("targetPosition")) {
                                    this.character();
                                    super.visitMethodInsn(
                                       184,
                                       "npcfw/ai/combat/NPCVirtualAim",
                                       "ballisticsAimPoint",
                                       "(Lzombie/iso/Vector3;Lzombie/characters/IsoGameCharacter;)Lzombie/iso/Vector3;",
                                       false
                                    );
                                 }
                              }

                              private void character() {
                                 super.visitVarInsn(25, 0);
                                 super.visitFieldInsn(
                                    180, "zombie/core/physics/BallisticsController", "isoGameCharacter", "Lzombie/characters/IsoGameCharacter;"
                                 );
                              }
                           }
                           : var6x;
                     }
                  }
               },
               0
            );
            byte[] var8 = var7.toByteArray();
            System.out.println("[NPCFW] BallisticsController patched.");
            return var8;
         } catch (Throwable var9) {
            System.out.println("[NPCFW] BallisticsController patch FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      } else {
         return null;
      }
   }

   private byte[] patchModelCulling(byte[] var1) {
      ClassReader var2 = new ClassReader(var1);
      ClassWriter var3 = new ClassWriter(var2, 1);
      final int[] var4 = new int[2];
      var2.accept(new ClassVisitor(589824, var3) {
         @Override
         public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5) {
            MethodVisitor var6 = super.visitMethod(var1, var2x, var3x, var4x, var5);
            if (var2x.equals("setSceneCulled") && var3x.equals("(Z)V")) {
               var4[0]++;
               return new MethodVisitor(589824, var6) {
                  @Override
                  public void visitCode() {
                     super.visitCode();
                     super.visitVarInsn(21, 1);
                     filter(this);
                     super.visitVarInsn(54, 1);
                  }
               };
            } else if (var2x.equals("allowsInvisibleAnimationSkips") && var3x.equals("()Z")) {
               var4[1]++;
               return new MethodVisitor(589824, var6) {
                  @Override
                  public void visitInsn(int var1) {
                     if (var1 == 172) {
                        filter(this);
                     }

                     super.visitInsn(var1);
                  }
               };
            } else {
               return var6;
            }
         }

         private void filter(MethodVisitor var1) {
            var1.visitVarInsn(25, 0);
            var1.visitMethodInsn(184, "npcfw/ai/combat/NPCVirtualAim", "allowModelCulling", "(ZLzombie/characters/IsoGameCharacter;)Z", false);
         }
      }, 0);
      if (var4[0] == 1 && var4[1] == 1) {
         return var3.toByteArray();
      } else {
         throw new IllegalStateException("Unsupported character model lifecycle");
      }
   }

   private static class UpdatePatchVisitor extends MethodVisitor {
      UpdatePatchVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitMethodInsn(int var1, String var2, String var3, String var4, boolean var5) {
         if (var1 == 184 && "zombie/input/AimingReticle".equals(var2) && "getX".equals(var3) && "(I)I".equals(var4)) {
            super.visitVarInsn(25, 0);
            super.visitFieldInsn(180, "zombie/core/physics/BallisticsController", "isoGameCharacter", "Lzombie/characters/IsoGameCharacter;");
            super.visitMethodInsn(184, "npcfw/ai/combat/NPCVirtualAim", "getReticleX", "(ILzombie/characters/IsoGameCharacter;)I", false);
         } else if (var1 == 184 && "zombie/input/AimingReticle".equals(var2) && "getY".equals(var3) && "(I)I".equals(var4)) {
            super.visitVarInsn(25, 0);
            super.visitFieldInsn(180, "zombie/core/physics/BallisticsController", "isoGameCharacter", "Lzombie/characters/IsoGameCharacter;");
            super.visitMethodInsn(184, "npcfw/ai/combat/NPCVirtualAim", "getReticleY", "(ILzombie/characters/IsoGameCharacter;)I", false);
         } else {
            super.visitMethodInsn(var1, var2, var3, var4, var5);
         }
      }
   }
}
