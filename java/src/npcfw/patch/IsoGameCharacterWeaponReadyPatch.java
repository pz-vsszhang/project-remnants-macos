package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

public final class IsoGameCharacterWeaponReadyPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/characters/IsoGameCharacter";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (var2 != null && "zombie/characters/IsoGameCharacter".equals(var2)) {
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
                     return (MethodVisitor)("isWeaponReady".equals(var2x) && "()Z".equals(var3x)
                        ? new IsoGameCharacterWeaponReadyPatch.IsWeaponReadyVisitor(var6x)
                        : var6x);
                  }
               },
               0
            );
            System.out.println("[NPCFW] IsoGameCharacter.isWeaponReady patched.");
            return var7.toByteArray();
         } catch (Throwable var8) {
            System.out.println("[NPCFW] IsoGameCharacter.isWeaponReady patch FAILED: " + var8.getMessage());
            var8.printStackTrace();
            return null;
         }
      } else {
         return null;
      }
   }

   private static final class IsWeaponReadyVisitor extends MethodVisitor {
      IsWeaponReadyVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitCode() {
         super.visitCode();
         Label var1 = new Label();
         super.visitVarInsn(25, 0);
         super.visitTypeInsn(193, "zombie/characters/IsoPlayer");
         super.visitJumpInsn(153, var1);
         super.visitVarInsn(25, 0);
         super.visitTypeInsn(192, "zombie/characters/IsoPlayer");
         super.visitMethodInsn(184, "npcfw/core/NPCPossession", "isAIControlledOriginal", "(Lzombie/characters/IsoPlayer;)Z", false);
         super.visitJumpInsn(153, var1);
         super.visitInsn(4);
         super.visitInsn(172);
         super.visitLabel(var1);
         super.visitFrame(3, 0, null, 0, null);
      }
   }
}
