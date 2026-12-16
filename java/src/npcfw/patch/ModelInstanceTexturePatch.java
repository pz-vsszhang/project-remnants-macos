package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.Arrays;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class ModelInstanceTexturePatch implements ClassFileTransformer {
   private static final String TARGET = "zombie/core/skinnedmodel/model/ModelInstanceTextureCreator";
   private static final String MODEL = "zombie/core/skinnedmodel/model/ModelInstance";
   private static final String TEXTURE = "zombie/core/textures/Texture";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/core/skinnedmodel/model/ModelInstanceTextureCreator".equals(var2)) {
         return null;
      } else {
         ClassReader var6 = new ClassReader(var5);
         final int[] var7 = new int[]{-1};
         var6.accept(new ClassVisitor(589824) {
            @Override
            public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
               return "render".equals(var2x) && "()V".equals(var3x) ? new MethodVisitor(589824) {
                  @Override
                  public void visitMaxs(int var1, int var2x) {
                     var7[0] = var2x;
                  }
               } : null;
            }
         }, 6);
         if (var7[0] < 0) {
            throw new IllegalStateException("Model texture render method missing");
         } else {
            ClassWriter var8 = new ClassWriter(var6, 1);
            final int[] var9 = new int[]{0, 0};
            var6.accept(
               new ClassVisitor(589824, var8) {
                  @Override
                  public MethodVisitor visitMethod(int var1, String var2, String var3, String var4, String[] var5) {
                     MethodVisitor var6 = super.visitMethod(var1, var2, var3, var4, var5);
                     return "render".equals(var2) && "()V".equals(var3)
                        ? new MethodVisitor(589824, var6) {
                           @Override
                           public void visitCode() {
                              super.visitCode();

                              for (int var1x = var7[0]; var1x < var7[0] + 2; var1x++) {
                                 super.visitInsn(1);
                                 super.visitVarInsn(58, var1x);
                              }
                           }

                           @Override
                           public void visitFieldInsn(int var1, String var2x, String var3x, String var4x) {
                              if ("zombie/core/skinnedmodel/model/ModelInstance".equals(var2x)
                                 && "tex".equals(var3x)
                                 && "Lzombie/core/textures/Texture;".equals(var4x)) {
                                 if (var1 == 180) {
                                    int var5x = ++var9[0];
                                    int var6x = var7[0] + (var5x <= 4 ? 0 : 1);
                                    if (var5x == 1 || var5x == 5) {
                                       super.visitFieldInsn(var1, var2x, var3x, var4x);
                                       super.visitInsn(89);
                                       super.visitVarInsn(58, var6x);
                                    } else if (var5x < 10) {
                                       super.visitInsn(87);
                                       super.visitVarInsn(25, var6x);
                                    } else {
                                       super.visitFieldInsn(var1, var2x, var3x, var4x);
                                    }
                                 } else {
                                    if (var1 == 181) {
                                       var9[1]++;
                                       if (var9[0] == 1 || var9[0] == 5) {
                                          int var7x = var7[0] + (var9[0] == 1 ? 0 : 1);
                                          super.visitInsn(89);
                                          super.visitVarInsn(58, var7x);
                                       }
                                    }

                                    super.visitFieldInsn(var1, var2x, var3x, var4x);
                                 }
                              } else {
                                 super.visitFieldInsn(var1, var2x, var3x, var4x);
                              }
                           }

                           @Override
                           public void visitFrame(int var1, int var2x, Object[] var3x, int var4x, Object[] var5x) {
                              Object[] var6x = new Object[var7[0] + 2];
                              Arrays.fill(var6x, Opcodes.TOP);
                              System.arraycopy(var3x, 0, var6x, 0, var2x);
                              var6x[var7[0]] = var6x[var7[0] + 1] = "zombie/core/textures/Texture";
                              super.visitFrame(-1, var6x.length, var6x, var4x, var5x);
                           }

                           @Override
                           public void visitMaxs(int var1, int var2x) {
                              super.visitMaxs(var1, var7[0] + 2);
                           }
                        }
                        : var6;
                  }
               },
               8
            );
            if (var9[0] == 10 && var9[1] == 3) {
               return var8.toByteArray();
            } else {
               throw new IllegalStateException("Model texture render layout changed");
            }
         }
      }
   }
}
