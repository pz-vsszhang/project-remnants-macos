package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class SaveQuitPlayerDBPatch implements ClassFileTransformer {
   private static final String GAME_WINDOW = "zombie/GameWindow";
   private static final String INGAME_STATE = "zombie/gameStates/IngameState";
   private static final String PLAYER_DB = "zombie/savefile/PlayerDB";

   @Override
   public byte[] transform(ClassLoader var1, final String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/GameWindow".equals(var2) && !"zombie/gameStates/IngameState".equals(var2) && !"zombie/savefile/PlayerDB".equals(var2)) {
         return null;
      } else {
         System.out.println("[NPCFW] Patching save-and-quit PlayerDB call sites in " + var2 + "...");

         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 1);
            final int[] var8 = new int[]{0};
            var6.accept(
               new ClassVisitor(589824, var7) {
                  @Override
                  public MethodVisitor visitMethod(int var1, final String var2x, final String var3x, String var4x, String[] var5x) {
                     MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                     return new MethodVisitor(589824, var6x) {
                        @Override
                        public void visitCode() {
                           super.visitCode();
                           if ("zombie/savefile/PlayerDB".equals(var2) && "savePlayerAsync".equals(var2x) && "(Lzombie/characters/IsoPlayer;)V".equals(var3x)) {
                              super.visitVarInsn(25, 1);
                              super.visitMethodInsn(
                                 184,
                                 "npcfw/core/NPCPossession",
                                 "playerForDatabaseSave",
                                 "(Lzombie/characters/IsoPlayer;)Lzombie/characters/IsoPlayer;",
                                 false
                              );
                              super.visitVarInsn(58, 1);
                              var8[0]++;
                           }
                        }

                        @Override
                        public void visitMethodInsn(int var1, String var2xx, String var3xx, String var4x, boolean var5x) {
                           if (!"zombie/savefile/PlayerDB".equals(var2)
                              && var1 == 182
                              && "zombie/savefile/PlayerDB".equals(var2xx)
                              && "saveLocalPlayersForce".equals(var3xx)
                              && "()V".equals(var4x)) {
                              super.visitMethodInsn(184, "npcfw/core/NPCPossession", "prepareForPlayerDBSave", "()V", false);
                              var8[0]++;
                           }

                           super.visitMethodInsn(var1, var2xx, var3xx, var4x, var5x);
                        }
                     };
                  }
               },
               0
            );
            if (var8[0] == 0) {
               System.out.println("[NPCFW] PlayerDB save patch found no target in " + var2 + ".");
               return null;
            } else {
               System.out.println("[NPCFW] PlayerDB save patch updated " + var8[0] + " target(s) in " + var2 + ".");
               return var7.toByteArray();
            }
         } catch (Throwable var9) {
            System.out.println("[NPCFW] Save-and-quit patch FAILED for " + var2 + ": " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      }
   }
}
