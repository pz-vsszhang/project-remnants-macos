package npcfw.patch;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class IsoGameCharacterStatsPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/characters/IsoGameCharacter";
   private static final String PLAYER_CLASS = "zombie/characters/IsoPlayer";
   private static final String HELPER_CLASS = "npcfw/core/PartyRestCoordinator";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/characters/IsoGameCharacter".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 1);
            IsoGameCharacterStatsPatch.StatsClassVisitor var8 = new IsoGameCharacterStatsPatch.StatsClassVisitor(var7);
            var6.accept(var8, 0);
            if (var8.replacements < 2) {
               log("[NPCFW] WARNING: vanilla stats patch replaced only " + var8.replacements + " local-player gate(s).");
            } else {
               log("[NPCFW] Vanilla stats patch replaced " + var8.replacements + " local-player gate(s).");
            }

            return var7.toByteArray();
         } catch (Throwable var9) {
            log("[NPCFW] Vanilla stats patch FAILED: " + var9.getMessage());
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

   private static final class StatsClassVisitor extends ClassVisitor {
      int replacements;

      StatsClassVisitor(ClassVisitor var1) {
         super(589824, var1);
      }

      @Override
      public MethodVisitor visitMethod(int var1, String var2, String var3, String var4, String[] var5) {
         MethodVisitor var6 = super.visitMethod(var1, var2, var3, var4, var5);
         boolean var7 = "()V".equals(var3) && ("updateStats_WakeState".equals(var2) || "updateThirst".equals(var2));
         return !var7
            ? var6
            : new MethodVisitor(589824, var6) {
               @Override
               public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                  if (var1 == 184
                     && "zombie/characters/IsoPlayer".equals(var2x)
                     && "getInstance".equals(var3x)
                     && "()Lzombie/characters/IsoPlayer;".equals(var4x)) {
                     super.visitVarInsn(25, 0);
                     super.visitMethodInsn(
                        184,
                        "npcfw/core/PartyRestCoordinator",
                        "getVanillaStatsGatePlayer",
                        "(Lzombie/characters/IsoGameCharacter;)Lzombie/characters/IsoPlayer;",
                        false
                     );
                     StatsClassVisitor.this.replacements++;
                  } else {
                     super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
                  }
               }
            };
      }
   }
}
