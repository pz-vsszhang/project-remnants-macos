package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;

public class FBORenderCellPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/iso/fboRenderChunk/FBORenderCell";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (var2 != null && var2.equals("zombie/iso/fboRenderChunk/FBORenderCell")) {
         System.out.println("[NPCFW] Patching FBORenderCell.renderMovingObject...");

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
                     return (MethodVisitor)("renderMovingObject".equals(var2x) && "(Lzombie/iso/IsoMovingObject;)V".equals(var3x)
                        ? new FBORenderCellPatch.RenderPatchVisitor(var6x)
                        : var6x);
                  }
               },
               0
            );
            byte[] var8 = var7.toByteArray();
            System.out.println("[NPCFW] FBORenderCell patched successfully.");
            return var8;
         } catch (Throwable var9) {
            System.out.println("[NPCFW] FBORenderCell patch FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      } else {
         return null;
      }
   }

   private static class RenderPatchVisitor extends MethodVisitor {
      private boolean patched = false;
      private int state = 0;

      RenderPatchVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitCode() {
         super.visitCode();
         Label var1 = new Label();
         super.visitVarInsn(25, 1);
         super.visitTypeInsn(193, "npcfw/core/IsoNPC");
         super.visitJumpInsn(153, var1);
         super.visitVarInsn(25, 1);
         super.visitTypeInsn(192, "zombie/characters/IsoPlayer");
         super.visitMethodInsn(182, "zombie/characters/IsoPlayer", "isLocalPlayer", "()Z", false);
         super.visitJumpInsn(153, var1);
         super.visitInsn(177);
         super.visitLabel(var1);
         System.out.println("[NPCFW] FBORenderCell: injected local-player subclass guard.");
      }

      @Override
      public void visitMethodInsn(int var1, String var2, String var3, String var4, boolean var5) {
         super.visitMethodInsn(var1, var2, var3, var4, var5);
         if (!this.patched && var1 == 182 && var3.equals("getClass")) {
            this.state = 1;
         }
      }

      @Override
      public void visitLdcInsn(Object var1) {
         super.visitLdcInsn(var1);
         if (!this.patched && this.state == 1 && var1 instanceof Type) {
            Type var2 = (Type)var1;
            if (var2.getInternalName().equals("zombie/characters/IsoPlayer")) {
               this.state = 2;
            }
         }
      }

      @Override
      public void visitJumpInsn(int var1, Label var2) {
         if (!this.patched && this.state == 2 && var1 == 166) {
            super.visitJumpInsn(var1, var2);
            super.visitVarInsn(25, 1);
            super.visitTypeInsn(192, "zombie/characters/IsoPlayer");
            super.visitMethodInsn(182, "zombie/characters/IsoPlayer", "isLocalPlayer", "()Z", false);
            super.visitJumpInsn(153, var2);
            this.patched = true;
            this.state = 0;
            System.out.println("[NPCFW] FBORenderCell: injected isLocalPlayer check.");
         } else {
            super.visitJumpInsn(var1, var2);
         }
      }
   }
}
