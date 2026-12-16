package npcfw.patch;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

public class IsoPlayerPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/characters/IsoPlayer";
   private static final String TARGET_METHOD = "updateInternal2";
   private static final String TARGET_DESC = "()Z";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/characters/IsoPlayer".equals(var2)) {
         return null;
      } else {
         logToFile("[NPCFW] transform() called for IsoPlayer, buffer size=" + var5.length);

         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 1);
            IsoPlayerPatch.PatchClassVisitor var8 = new IsoPlayerPatch.PatchClassVisitor(var7);
            var6.accept(var8, 0);
            byte[] var9 = var7.toByteArray();
            logToFile("[NPCFW] Patch applied. patchedA=" + var8.getPatchedA() + " patchedB=" + var8.getPatchedB());
            if (var8.getPatchedA() > 0 && var8.getPatchedB() > 0) {
               logToFile("[NPCFW] IsoPlayer.updateInternal2 patched successfully.");
            } else {
               logToFile("[NPCFW] WARNING: Not all patches applied! patchedA=" + var8.getPatchedA() + " patchedB=" + var8.getPatchedB());
            }

            return var9;
         } catch (Throwable var10) {
            logToFile("[NPCFW] IsoPlayer patch FAILED: " + var10.getMessage());
            return null;
         }
      }
   }

   private static void logToFile(String var0) {
      try (PrintWriter var1 = new PrintWriter(new FileWriter("NPCFW_patch_log.txt", true))) {
         var1.println(var0);
      } catch (Exception var6) {
      }
   }

   private static class PatchClassVisitor extends ClassVisitor {
      private int patchedA = 0;
      private int patchedB = 0;
      private int patchedCursor = 0;
      private int patchedWeaponReady = 0;

      PatchClassVisitor(ClassVisitor var1) {
         super(589824, var1);
      }

      public int getPatchedA() {
         return this.patchedA;
      }

      public int getPatchedB() {
         return this.patchedB;
      }

      @Override
      public MethodVisitor visitMethod(int var1, String var2, String var3, String var4, String[] var5) {
         MethodVisitor var6 = super.visitMethod(var1, var2, var3, var4, var5);
         if ("getAimVector".equals(var2) && "(Lzombie/iso/Vector2;)Lzombie/iso/Vector2;".equals(var3)) {
            return new MethodVisitor(589824, var6) {
               @Override
               public void visitCode() {
                  super.visitCode();
                  Label var1x = new Label();
                  super.visitVarInsn(25, 0);
                  super.visitMethodInsn(184, "npcfw/ai/combat/NPCVirtualAim", "hasVirtualAim", "(Lzombie/characters/IsoGameCharacter;)Z", false);
                  super.visitJumpInsn(153, var1x);
                  super.visitVarInsn(25, 0);
                  super.visitVarInsn(25, 1);
                  super.visitMethodInsn(
                     184, "npcfw/ai/combat/NPCVirtualAim", "getAimVector", "(Lzombie/characters/IsoPlayer;Lzombie/iso/Vector2;)Lzombie/iso/Vector2;", false
                  );
                  super.visitInsn(176);
                  super.visitLabel(var1x);
                  super.visitFrame(3, 0, null, 0, null);
                  Label var2x = new Label();
                  super.visitVarInsn(25, 0);
                  super.visitMethodInsn(182, "zombie/characters/IsoPlayer", "isNpc", "()Z", false);
                  super.visitJumpInsn(153, var2x);
                  super.visitVarInsn(25, 1);
                  super.visitVarInsn(25, 0);
                  super.visitMethodInsn(182, "zombie/characters/IsoPlayer", "getForwardDirection", "()Lzombie/iso/Vector2;", false);
                  super.visitFieldInsn(180, "zombie/iso/Vector2", "x", "F");
                  super.visitVarInsn(25, 0);
                  super.visitMethodInsn(182, "zombie/characters/IsoPlayer", "getForwardDirection", "()Lzombie/iso/Vector2;", false);
                  super.visitFieldInsn(180, "zombie/iso/Vector2", "y", "F");
                  super.visitMethodInsn(182, "zombie/iso/Vector2", "set", "(FF)Lzombie/iso/Vector2;", false);
                  super.visitInsn(176);
                  super.visitLabel(var2x);
                  super.visitFrame(3, 0, null, 0, null);
                  IsoPlayerPatch.logToFile("[NPCFW] Patched getAimVector: virtual aim first, forwardDirection fallback for NPCs");
               }
            };
         } else if ("setAngleFromAim".equals(var2) && "()V".equals(var3)) {
            return new MethodVisitor(589824, var6) {
               @Override
               public void visitCode() {
                  super.visitCode();
                  Label var1 = new Label();
                  super.visitVarInsn(25, 0);
                  super.visitMethodInsn(184, "npcfw/ai/combat/NPCVirtualAim", "applyAngleFromAim", "(Lzombie/characters/IsoPlayer;)Z", false);
                  super.visitJumpInsn(153, var1);
                  super.visitInsn(177);
                  super.visitLabel(var1);
                  super.visitFrame(3, 0, null, 0, null);
                  Label var2 = new Label();
                  super.visitVarInsn(25, 0);
                  super.visitMethodInsn(182, "zombie/characters/IsoPlayer", "isNpc", "()Z", false);
                  super.visitJumpInsn(153, var2);
                  super.visitInsn(177);
                  super.visitLabel(var2);
                  super.visitFrame(3, 0, null, 0, null);
                  IsoPlayerPatch.logToFile("[NPCFW] Patched setAngleFromAim: virtual aim first, skip fallback for NPCs");
               }
            };
         } else if ("updateCursorVisibility".equals(var2) && "()V".equals(var3)) {
            this.patchedCursor++;
            return new MethodVisitor(589824, var6) {
               @Override
               public void visitCode() {
                  super.visitCode();
                  Label var1 = new Label();
                  super.visitVarInsn(25, 0);
                  super.visitMethodInsn(184, "npcfw/core/NPCPossession", "isCursorControlledCharacter", "(Ljava/lang/Object;)Z", false);
                  super.visitJumpInsn(154, var1);
                  super.visitInsn(177);
                  super.visitLabel(var1);
                  super.visitFrame(3, 0, null, 0, null);
                  IsoPlayerPatch.logToFile("[NPCFW] Patched updateCursorVisibility: only the controlled body can hide cursor");
               }
            };
         } else if ("isWeaponReady".equals(var2) && "()Z".equals(var3)) {
            this.patchedWeaponReady++;
            return new MethodVisitor(589824, var6) {
               @Override
               public void visitCode() {
                  super.visitCode();
                  Label var1 = new Label();
                  super.visitVarInsn(25, 0);
                  super.visitMethodInsn(184, "npcfw/core/NPCPossession", "isAIControlledOriginal", "(Lzombie/characters/IsoPlayer;)Z", false);
                  super.visitJumpInsn(153, var1);
                  super.visitInsn(4);
                  super.visitInsn(172);
                  super.visitLabel(var1);
                  super.visitFrame(3, 0, null, 0, null);
                  IsoPlayerPatch.logToFile("[NPCFW] Patched isWeaponReady: AI-controlled original body bypass");
               }
            };
         } else if ("updateInternal2".equals(var2) && "()Z".equals(var3)) {
            final IsoPlayerPatch.PatchMethodVisitor var7 = new IsoPlayerPatch.PatchMethodVisitor(var6);
            return new MethodVisitor(589824, var7) {
               @Override
               public void visitEnd() {
                  super.visitEnd();
                  PatchClassVisitor.this.patchedA = var7.patchedA;
                  PatchClassVisitor.this.patchedB = var7.patchedB;
                  IsoPlayerPatch.logToFile(
                     "[NPCFW] updateInternal2 visited. aimingCalls=" + var7.aimingCallCount + " patchedA=" + var7.patchedA + " patchedB=" + var7.patchedB
                  );
               }
            };
         } else {
            return var6;
         }
      }
   }

   private static class PatchMethodVisitor extends MethodVisitor {
      private int aimingCallCount = 0;
      private boolean awaitingPatternA_IFEQ = false;
      private int patchedA = 0;
      private boolean awaitingPatternB_IFNE = false;
      private boolean awaitingPatternB_isJustMoved = false;
      private boolean awaitingPatternB_IFEQ = false;
      private int patchedB = 0;

      PatchMethodVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitMethodInsn(int var1, String var2, String var3, String var4, boolean var5) {
         super.visitMethodInsn(var1, var2, var3, var4, var5);
         boolean var6 = var1 == 182 && "isAiming".equals(var3) && "()Z".equals(var4);
         boolean var7 = var1 == 182 && "isJustMoved".equals(var3) && "()Z".equals(var4);
         if (var6) {
            this.aimingCallCount++;
            this.awaitingPatternA_IFEQ = false;
            this.awaitingPatternB_IFNE = false;
            this.awaitingPatternB_isJustMoved = false;
            this.awaitingPatternB_IFEQ = false;
            if (this.aimingCallCount == 8 && this.patchedA == 0) {
               this.awaitingPatternA_IFEQ = true;
            }

            if (this.aimingCallCount == 9 && this.patchedB == 0) {
               this.awaitingPatternB_IFNE = true;
            }
         }

         if (var7 && this.awaitingPatternB_isJustMoved) {
            this.awaitingPatternB_isJustMoved = false;
            this.awaitingPatternB_IFEQ = true;
         }
      }

      @Override
      public void visitJumpInsn(int var1, Label var2) {
         if (this.awaitingPatternA_IFEQ && var1 == 153 && this.patchedA == 0) {
            this.awaitingPatternA_IFEQ = false;
            super.visitJumpInsn(var1, var2);
            this.injectNpcSkip(var2);
            this.patchedA++;
         } else if (this.awaitingPatternB_IFNE && var1 == 154 && this.patchedB == 0) {
            this.awaitingPatternB_IFNE = false;
            this.awaitingPatternB_isJustMoved = true;
            super.visitJumpInsn(var1, var2);
         } else if (this.awaitingPatternB_IFEQ && var1 == 153 && this.patchedB == 0) {
            this.awaitingPatternB_IFEQ = false;
            super.visitJumpInsn(var1, var2);
            this.injectNpcSkip(var2);
            this.patchedB++;
         } else {
            super.visitJumpInsn(var1, var2);
         }
      }

      private void injectNpcSkip(Label var1) {
         super.visitVarInsn(25, 0);
         super.visitMethodInsn(182, "zombie/characters/IsoPlayer", "isNpc", "()Z", false);
         super.visitJumpInsn(154, var1);
      }
   }
}
