package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import npcfw.ai.NPCFactionRelations;
import npcfw.core.IsoNPC;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.action.ActionContext;
import zombie.iso.IsoMovingObject;

public final class IsoMovingObjectBumpPatch implements ClassFileTransformer {
   private static final String TARGET = "zombie/iso/IsoMovingObject";
   private static final String PATCH = "npcfw/patch/IsoMovingObjectBumpPatch";
   private static volatile boolean npcBumpingDisabled;

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/iso/IsoMovingObject".equals(var2)) {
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
            final boolean[] var8 = new boolean[]{false, false, false};
            var6.accept(new ClassVisitor(589824, var7) {
               @Override
               public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                  MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                  return (MethodVisitor)("separate".equals(var2x) && "()V".equals(var3x) ? new IsoMovingObjectBumpPatch.SeparateVisitor(var6x, var8) : var6x);
               }
            }, 0);
            if (var8[0] && var8[1] && var8[2]) {
               System.out.println("[NPCFW] Dense-horde bump animation guard patched successfully.");
               return var7.toByteArray();
            } else {
               throw new IllegalStateException("IsoMovingObject.separate bump blocks not found");
            }
         } catch (Throwable var9) {
            System.out.println("[NPCFW] Dense-horde bump animation guard FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      }
   }

   public static boolean shouldStartBump(IsoGameCharacter var0) {
      try {
         ActionContext var1 = var0 == null ? null : var0.getActionContext();
         return shouldStartBumpState(var1 == null ? null : var1.getCurrentStateName());
      } catch (Throwable var2) {
         return true;
      }
   }

   public static void setNPCBumpingDisabled(boolean var0) {
      npcBumpingDisabled = var0;
   }

   public static boolean separatePair(boolean var0, IsoMovingObject var1, IsoMovingObject var2) {
      return var0 && !NPCFactionRelations.allowsPlayerPassage(var1, var2);
   }

   public static boolean shouldSkipBump(boolean var0, IsoMovingObject var1, IsoMovingObject var2) {
      boolean var3 = var1 instanceof IsoPlayer && var2 instanceof IsoPlayer && (var1 instanceof IsoNPC || var2 instanceof IsoNPC);
      return shouldSkipBump(var0, var3);
   }

   static boolean shouldSkipBump(boolean var0, boolean var1) {
      return var0 || npcBumpingDisabled && var1;
   }

   static boolean shouldStartBumpState(String var0) {
      return !"bumped".equalsIgnoreCase(var0) && !"bumped-bump".equalsIgnoreCase(var0);
   }

   private static final class SeparateVisitor extends MethodVisitor {
      private final boolean[] patched;
      private final Label skipBump = new Label();
      private int clockCalls;
      private int solidCalls;
      private boolean guardInserted;

      private SeparateVisitor(MethodVisitor var1, boolean[] var2) {
         super(589824, var1);
         this.patched = var2;
      }

      @Override
      public void visitEnd() {
         if (this.solidCalls != 2) {
            throw new IllegalStateException("Unexpected separation candidate checks: " + this.solidCalls);
         } else {
            super.visitEnd();
         }
      }

      @Override
      public void visitMethodInsn(int var1, String var2, String var3, String var4, boolean var5) {
         if (var1 == 184 && "java/lang/System".equals(var2) && "currentTimeMillis".equals(var3) && "()J".equals(var4) && ++this.clockCalls == 2) {
            super.visitInsn(89);
            super.visitMethodInsn(184, "npcfw/patch/IsoMovingObjectBumpPatch", "shouldStartBump", "(Lzombie/characters/IsoGameCharacter;)Z", false);
            Label var6 = new Label();
            super.visitJumpInsn(154, var6);
            super.visitInsn(87);
            super.visitJumpInsn(167, this.skipBump);
            super.visitLabel(var6);
            this.guardInserted = true;
         }

         super.visitMethodInsn(var1, var2, var3, var4, var5);
         if (var1 == 182 && "zombie/iso/IsoMovingObject".equals(var2) && "isSolidForSeparate".equals(var3) && "()Z".equals(var4) && ++this.solidCalls == 2) {
            super.visitVarInsn(25, 0);
            super.visitVarInsn(25, 9);
            super.visitMethodInsn(
               184, "npcfw/patch/IsoMovingObjectBumpPatch", "separatePair", "(ZLzombie/iso/IsoMovingObject;Lzombie/iso/IsoMovingObject;)Z", false
            );
            this.patched[2] = true;
         }

         if (var1 == 182 && "zombie/characters/IsoPlayer".equals(var2) && "isAttackType".equals(var3) && "(Lzombie/AttackType;)Z".equals(var4)) {
            super.visitVarInsn(25, 0);
            super.visitVarInsn(25, 9);
            super.visitMethodInsn(
               184, "npcfw/patch/IsoMovingObjectBumpPatch", "shouldSkipBump", "(ZLzombie/iso/IsoMovingObject;Lzombie/iso/IsoMovingObject;)Z", false
            );
            this.patched[1] = true;
         }

         if (this.guardInserted
            && var1 == 182
            && "zombie/characters/action/ActionContext".equals(var2)
            && "reportEvent".equals(var3)
            && "(Ljava/lang/String;)V".equals(var4)) {
            super.visitLabel(this.skipBump);
            this.patched[0] = true;
            this.guardInserted = false;
         }
      }
   }
}
