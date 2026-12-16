package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

public final class IsoGameCharacterNamePatch implements ClassFileTransformer {
   private static final String TARGET = "zombie/characters/IsoGameCharacter";
   private static final String ISO_PLAYER = "zombie/characters/IsoPlayer";
   private static final String BRIDGE = "npcfw/ui/NPCVanillaPresentation";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/characters/IsoGameCharacter".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 2) {
               @Override
               protected String getCommonSuperClass(String var1, String var2x) {
                  return "java/lang/Object";
               }
            };
            IsoGameCharacterNamePatch.NameClassVisitor var8 = new IsoGameCharacterNamePatch.NameClassVisitor(var7);
            var6.accept(var8, 0);
            if (var8.finalDrawHooks == 1 && var8.remoteReads == 1 && var8.serverOptionReads == 2) {
               System.out.println("[NPCFW] IsoGameCharacter vanilla NPC names patched.");
               return var7.toByteArray();
            } else {
               throw new IllegalStateException(
                  "unexpected vanilla name shape: finalDrawHooks="
                     + var8.finalDrawHooks
                     + " remoteReads="
                     + var8.remoteReads
                     + " serverOptionReads="
                     + var8.serverOptionReads
               );
            }
         } catch (Throwable var9) {
            System.out.println("[NPCFW] IsoGameCharacter NPC name patch FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      }
   }

   private static final class NameClassVisitor extends ClassVisitor {
      private int finalDrawHooks;
      private int remoteReads;
      private int serverOptionReads;

      private NameClassVisitor(ClassVisitor var1) {
         super(589824, var1);
      }

      @Override
      public MethodVisitor visitMethod(int var1, String var2, String var3, String var4, String[] var5) {
         MethodVisitor var6 = super.visitMethod(var1, var2, var3, var4, var5);
         if ("renderlast".equals(var2) && "()V".equals(var3)) {
            return new MethodVisitor(589824, var6) {
               private boolean hooked;

               @Override
               public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                  if (!this.hooked && var1 == 182 && "zombie/characters/IsoGameCharacter".equals(var2x) && "playerIsSelf".equals(var3x) && "()Z".equals(var4x)) {
                     Label var6x = new Label();
                     super.visitVarInsn(25, 0);
                     super.visitFieldInsn(180, "zombie/characters/IsoGameCharacter", "userName", "Lzombie/ui/TextDrawObject;");
                     super.visitJumpInsn(198, var6x);
                     super.visitVarInsn(25, 0);
                     super.visitMethodInsn(184, "npcfw/ui/NPCVanillaPresentation", "shouldForcePartyName", "(Lzombie/characters/IsoGameCharacter;)Z", false);
                     super.visitJumpInsn(153, var6x);
                     super.visitVarInsn(25, 0);
                     super.visitInsn(4);
                     super.visitFieldInsn(181, "zombie/characters/IsoGameCharacter", "canSeeCurrent", "Z");
                     super.visitVarInsn(25, 0);
                     super.visitInsn(4);
                     super.visitFieldInsn(181, "zombie/characters/IsoGameCharacter", "drawUserName", "Z");
                     super.visitVarInsn(25, 0);
                     super.visitMethodInsn(182, "zombie/characters/IsoGameCharacter", "updateUserName", "()V", false);
                     super.visitLabel(var6x);
                     this.hooked = true;
                     NameClassVisitor.this.finalDrawHooks++;
                  }

                  super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
               }
            };
         } else {
            return "updateUserName".equals(var2) && "()V".equals(var3)
               ? new MethodVisitor(589824, var6) {
                  private boolean afterRemote;

                  @Override
                  public void visitFieldInsn(int var1, String var2x, String var3x, String var4x) {
                     if (var1 == 180 && "zombie/characters/IsoPlayer".equals(var2x) && "remote".equals(var3x) && "Z".equals(var4x)) {
                        NameClassVisitor.this.remoteReads++;
                        super.visitMethodInsn(184, "npcfw/ui/NPCVanillaPresentation", "isRemoteForName", "(Lzombie/characters/IsoPlayer;)Z", false);
                        this.afterRemote = true;
                     } else {
                        super.visitFieldInsn(var1, var2x, var3x, var4x);
                     }
                  }

                  @Override
                  public void visitMethodInsn(int var1, String var2, String var3, String var4, boolean var5) {
                     if (this.afterRemote
                        && var1 == 182
                        && "zombie/network/ServerOptions$BooleanServerOption".equals(var2)
                        && "getValue".equals(var3)
                        && "()Z".equals(var4)
                        && NameClassVisitor.this.serverOptionReads < 2) {
                        NameClassVisitor.this.serverOptionReads++;
                        super.visitMethodInsn(var1, var2, var3, var4, var5);
                        super.visitVarInsn(25, 0);
                        super.visitFieldInsn(180, "zombie/characters/IsoGameCharacter", "isoPlayer", "Lzombie/characters/IsoPlayer;");
                        super.visitMethodInsn(184, "npcfw/ui/NPCVanillaPresentation", "allowDisplayNameOption", "(ZLzombie/characters/IsoPlayer;)Z", false);
                     } else {
                        super.visitMethodInsn(var1, var2, var3, var4, var5);
                     }
                  }
               }
               : var6;
         }
      }
   }
}
