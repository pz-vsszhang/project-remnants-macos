package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public class IsoPlayerDeathEventPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/characters/IsoPlayer";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (var2 != null && var2.equals("zombie/characters/IsoPlayer")) {
         System.out.println("[NPCFW] Patching IsoPlayer.OnDeath (death-event redirect)...");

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
                  return (MethodVisitor)("OnDeath".equals(var2x) && "()V".equals(var3x) ? new IsoPlayerDeathEventPatch.OnDeathVisitor(var6x) : var6x);
               }
            }, 0);
            byte[] var8 = var7.toByteArray();
            System.out.println("[NPCFW] IsoPlayer.OnDeath patched successfully.");
            return var8;
         } catch (Throwable var9) {
            System.out.println("[NPCFW] IsoPlayer.OnDeath patch FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      } else {
         return null;
      }
   }

   private static class OnDeathVisitor extends MethodVisitor {
      private boolean sawDeathLdc = false;
      private boolean patched = false;

      OnDeathVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitLdcInsn(Object var1) {
         if (!this.patched && var1 instanceof String && "OnPlayerDeath".equals(var1)) {
            this.sawDeathLdc = true;
         }

         super.visitLdcInsn(var1);
      }

      @Override
      public void visitMethodInsn(int var1, String var2, String var3, String var4, boolean var5) {
         if (!this.patched
            && this.sawDeathLdc
            && var1 == 184
            && "zombie/Lua/LuaEventManager".equals(var2)
            && "triggerEvent".equals(var3)
            && "(Ljava/lang/String;Ljava/lang/Object;)V".equals(var4)) {
            super.visitMethodInsn(184, "npcfw/core/NPCPossession", "onLocalPlayerDeathEvent", "(Ljava/lang/String;Ljava/lang/Object;)V", false);
            this.patched = true;
            this.sawDeathLdc = false;
            System.out.println("[NPCFW] OnDeath: redirected OnPlayerDeath trigger.");
         } else {
            super.visitMethodInsn(var1, var2, var3, var4, var5);
         }
      }
   }
}
