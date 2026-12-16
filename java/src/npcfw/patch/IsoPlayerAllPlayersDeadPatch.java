package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

public class IsoPlayerAllPlayersDeadPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/characters/IsoPlayer";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (var2 != null && var2.equals("zombie/characters/IsoPlayer")) {
         System.out.println("[NPCFW] Patching IsoPlayer.allPlayersDead (party-aware)...");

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
                     return (MethodVisitor)("allPlayersDead".equals(var2x) && "()Z".equals(var3x)
                        ? new IsoPlayerAllPlayersDeadPatch.AllPlayersDeadVisitor(var6x)
                        : var6x);
                  }
               },
               0
            );
            byte[] var8 = var7.toByteArray();
            System.out.println("[NPCFW] IsoPlayer.allPlayersDead patched successfully.");
            return var8;
         } catch (Throwable var9) {
            System.out.println("[NPCFW] IsoPlayer.allPlayersDead patch FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      } else {
         return null;
      }
   }

   private static class AllPlayersDeadVisitor extends MethodVisitor {
      AllPlayersDeadVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitCode() {
         super.visitCode();
         Label var1 = new Label();
         super.visitMethodInsn(184, "npcfw/core/NPCPossession", "hasLivingPartyMember", "()Z", false);
         super.visitJumpInsn(153, var1);
         super.visitInsn(3);
         super.visitInsn(172);
         super.visitLabel(var1);
      }
   }
}
