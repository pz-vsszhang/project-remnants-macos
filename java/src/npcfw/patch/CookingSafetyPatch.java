package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class CookingSafetyPatch implements ClassFileTransformer {
   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/inventory/types/Food".equals(var2)) {
         return null;
      } else {
         ClassReader var6 = new ClassReader(var5);
         ClassWriter var7 = new ClassWriter(var6, 1);
         final int[] var8 = new int[]{0};
         var6.accept(
            new ClassVisitor(589824, var7) {
               @Override
               public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                  MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                  if ("update".equals(var2x) && "()V".equals(var3x)) {
                     var8[0]++;
                     return new MethodVisitor(589824, var6x) {
                        private void guard() {
                           super.visitVarInsn(25, 0);
                           super.visitMethodInsn(
                              184, "npcfw/safehouse/cooking/CookingStationSafety", "guardFoodUpdate", "(Lzombie/inventory/types/Food;)V", false
                           );
                        }

                        @Override
                        public void visitCode() {
                           super.visitCode();
                           this.guard();
                        }

                        @Override
                        public void visitInsn(int var1) {
                           if (var1 == 177) {
                              this.guard();
                           }

                           super.visitInsn(var1);
                        }
                     };
                  } else {
                     return var6x;
                  }
               }
            },
            0
         );
         if (var8[0] != 1) {
            throw new IllegalStateException("Cooking safety update signature changed");
         } else {
            return var7.toByteArray();
         }
      }
   }
}
