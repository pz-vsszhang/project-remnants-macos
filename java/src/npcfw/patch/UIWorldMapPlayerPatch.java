package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class UIWorldMapPlayerPatch implements ClassFileTransformer {
   private static final String TARGET = "zombie/worldMap/UIWorldMap";
   private static final String BRIDGE = "npcfw/ui/NPCVanillaPresentation";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/worldMap/UIWorldMap".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 1);
            final boolean[] var8 = new boolean[]{false};
            var6.accept(
               new ClassVisitor(589824, var7) {
                  @Override
                  public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                     MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                     return "render".equals(var2x) && "()V".equals(var3x)
                        ? new MethodVisitor(589824, var6x) {
                           @Override
                           public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                              super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
                              if (!var8[0]
                                 && var1 == 182
                                 && "zombie/worldMap/UIWorldMap".equals(var2x)
                                 && "renderRemotePlayers".equals(var3x)
                                 && "()V".equals(var4x)) {
                                 super.visitVarInsn(25, 0);
                                 super.visitMethodInsn(184, "npcfw/ui/NPCVanillaPresentation", "renderNPCsOnMap", "(Lzombie/worldMap/UIWorldMap;)V", false);
                                 var8[0] = true;
                              }
                           }
                        }
                        : var6x;
                  }
               },
               0
            );
            if (!var8[0]) {
               throw new IllegalStateException("UIWorldMap.render remote-player anchor not found");
            } else {
               System.out.println("[NPCFW] UIWorldMap vanilla NPC markers patched.");
               return var7.toByteArray();
            }
         } catch (Throwable var9) {
            System.out.println("[NPCFW] UIWorldMap NPC marker patch FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      }
   }
}
