package npcfw.patch;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class IngameStateActionProgressPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/gameStates/IngameState";
   private static final String BRIDGE_CLASS = "npcfw/ui/NPCActionProgressBars";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/gameStates/IngameState".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 1);
            IngameStateActionProgressPatch.ProgressClassVisitor var8 = new IngameStateActionProgressPatch.ProgressClassVisitor(var7);
            var6.accept(var8, 0);
            if (var8.updateHooked && var8.renderHooked) {
               log("[NPCFW] IngameState action progress patch installed.");
            } else {
               log("[NPCFW] WARNING: IngameState action progress patch incomplete update=" + var8.updateHooked + " render=" + var8.renderHooked);
            }

            return var7.toByteArray();
         } catch (Throwable var9) {
            log("[NPCFW] IngameState action progress patch FAILED: " + var9.getMessage());
            return null;
         }
      }
   }

   private static void log(String var0) {
      try {
         System.out.println(var0);
      } catch (Throwable var7) {
      }

      try (PrintWriter var1 = new PrintWriter(new FileWriter("NPCFW_patch_log.txt", true))) {
         var1.println(var0);
      } catch (Throwable var6) {
      }
   }

   private static final class ProgressClassVisitor extends ClassVisitor {
      boolean updateHooked;
      boolean renderHooked;

      ProgressClassVisitor(ClassVisitor var1) {
         super(589824, var1);
      }

      @Override
      public MethodVisitor visitMethod(int var1, String var2, String var3, String var4, String[] var5) {
         MethodVisitor var6 = super.visitMethod(var1, var2, var3, var4, var5);
         if ("renderFrameInternal".equals(var2) && "(I)V".equals(var3)) {
            return new MethodVisitor(589824, var6) {
               @Override
               public void visitCode() {
                  super.visitCode();
                  super.visitVarInsn(21, 1);
                  super.visitMethodInsn(184, "npcfw/ui/NPCActionProgressBars", "update", "(I)V", false);
                  ProgressClassVisitor.this.updateHooked = true;
               }
            };
         } else {
            return "renderFrameTextInternal".equals(var2) && "(I)V".equals(var3) ? new MethodVisitor(589824, var6) {
               private boolean injected;

               @Override
               public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                  if (!this.injected && var1 == 182 && "zombie/iso/WorldMarkers".equals(var2x) && "render".equals(var3x) && "()V".equals(var4x)) {
                     super.visitVarInsn(21, 1);
                     super.visitMethodInsn(184, "npcfw/ui/NPCActionProgressBars", "render", "(I)V", false);
                     this.injected = true;
                     ProgressClassVisitor.this.renderHooked = true;
                  }

                  super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
               }
            } : var6;
         }
      }
   }
}
