package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

public class IsoPlayerIsJustMovedPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/characters/IsoPlayer";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (var2 != null && var2.equals("zombie/characters/IsoPlayer")) {
         System.out.println("[NPCFW] Patching IsoPlayer.isJustMoved...");

         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 2) {
               @Override
               protected String getCommonSuperClass(String var1, String var2x) {
                  return "java/lang/Object";
               }
            };
            var6.accept(new ClassVisitor(589824, var7) {
               @Override
               public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                  MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                  return (MethodVisitor)("isJustMoved".equals(var2x) && "()Z".equals(var3x) ? new IsoPlayerIsJustMovedPatch.IsJustMovedVisitor(var6x) : var6x);
               }
            }, 0);
            byte[] var8 = var7.toByteArray();
            System.out.println("[NPCFW] IsoPlayer.isJustMoved patched successfully.");
            return var8;
         } catch (Throwable var9) {
            System.out.println("[NPCFW] IsoPlayer.isJustMoved patch FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      } else {
         return null;
      }
   }

   private static class IsJustMovedVisitor extends MethodVisitor {
      IsJustMovedVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitCode() {
         super.visitCode();
         Label var1 = new Label();
         Label var2 = new Label();
         new Label();
         super.visitVarInsn(25, 0);
         super.visitMethodInsn(182, "zombie/characters/IsoPlayer", "isNpc", "()Z", false);
         super.visitJumpInsn(153, var1);
         super.visitVarInsn(25, 0);
         super.visitFieldInsn(180, "zombie/characters/IsoPlayer", "playerMoveDir", "Lzombie/iso/Vector2;");
         super.visitFieldInsn(180, "zombie/iso/Vector2", "x", "F");
         super.visitInsn(11);
         super.visitInsn(149);
         super.visitJumpInsn(154, var2);
         super.visitVarInsn(25, 0);
         super.visitFieldInsn(180, "zombie/characters/IsoPlayer", "playerMoveDir", "Lzombie/iso/Vector2;");
         super.visitFieldInsn(180, "zombie/iso/Vector2", "y", "F");
         super.visitInsn(11);
         super.visitInsn(149);
         super.visitJumpInsn(153, var1);
         super.visitLabel(var2);
         super.visitInsn(4);
         super.visitInsn(172);
         super.visitLabel(var1);
      }
   }
}
