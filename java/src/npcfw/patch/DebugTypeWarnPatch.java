package npcfw.patch;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

public class DebugTypeWarnPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/debug/DebugType";
   private static final String NOISY_SKINNING_WARNING = "skinningData is null, matrixPalette may be invalid";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/debug/DebugType".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var14 = new ClassReader(var5);
            ClassWriter var15 = new ClassWriter(var14, 1);
            var14.accept(new ClassVisitor(589824, var15) {
               @Override
               public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                  MethodVisitor var6 = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                  boolean var7 = "warn".equals(var2x) && ("(Ljava/lang/Object;)V".equals(var3x) || "(Ljava/lang/String;[Ljava/lang/Object;)V".equals(var3x));
                  return !var7 ? var6 : new MethodVisitor(589824, var6) {
                     @Override
                     public void visitCode() {
                        super.visitCode();
                        Label var1x = new Label();
                        super.visitLdcInsn("skinningData is null, matrixPalette may be invalid");
                        super.visitVarInsn(25, 1);
                        super.visitMethodInsn(182, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false);
                        super.visitJumpInsn(153, var1x);
                        super.visitInsn(177);
                        super.visitLabel(var1x);
                        super.visitFrame(3, 0, null, 0, null);
                     }
                  };
               }
            }, 0);
            return var15.toByteArray();
         } catch (Throwable var13) {
            Throwable var6 = var13;

            try (PrintWriter var7 = new PrintWriter(new FileWriter("NPCFW_patch_log.txt", true))) {
               var7.println("[NPCFW] DebugTypeWarnPatch failed: " + var6);
            } catch (Exception var12) {
            }

            return null;
         }
      }
   }
}
