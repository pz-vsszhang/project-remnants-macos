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

public final class XPShortOverloadPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/characters/IsoGameCharacter$XP";
   private static final String PERK_DESC = "Lzombie/characters/skills/PerkFactory$Perk;";
   private static final String CHARACTER_DESC = "Lzombie/characters/IsoGameCharacter;";
   private static final String XP_DESC = "Lzombie/characters/IsoGameCharacter$XP;";
   private static final String HOOK_OWNER = "npcfw/core/NPCProgression";
   private static final String HOOK_NAME = "awardShortXPIfPartyAI";
   private static final String HOOK_DESC = "(Lzombie/characters/IsoGameCharacter;Lzombie/characters/IsoGameCharacter$XP;Lzombie/characters/skills/PerkFactory$Perk;FZZ)Z";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/characters/IsoGameCharacter$XP".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 1);
            XPShortOverloadPatch.PatchClassVisitor var8 = new XPShortOverloadPatch.PatchClassVisitor(var7);
            var6.accept(var8, 0);
            if (var8.patched == 0) {
               return null;
            } else {
               log("[NPCFW] XP short overload patch applied. methods=" + var8.patched);
               return var7.toByteArray();
            }
         } catch (Throwable var9) {
            log("[NPCFW] XP short overload patch FAILED: " + var9.getMessage());
            return null;
         }
      }
   }

   private static void log(String var0) {
      try (PrintWriter var1 = new PrintWriter(new FileWriter("NPCFW_patch_log.txt", true))) {
         var1.println(var0);
      } catch (Exception var6) {
      }
   }

   private static enum BooleanMode {
      TRUE,
      FALSE,
      INVERT_VAR3,
      LOAD_VAR4;
   }

   private static final class EntryVisitor extends MethodVisitor {
      private final XPShortOverloadPatch.BooleanMode doBoostMode;
      private final XPShortOverloadPatch.BooleanMode haloMode;

      EntryVisitor(MethodVisitor var1, XPShortOverloadPatch.BooleanMode var2, XPShortOverloadPatch.BooleanMode var3) {
         super(589824, var1);
         this.doBoostMode = var2;
         this.haloMode = var3;
      }

      @Override
      public void visitCode() {
         super.visitCode();
         Label var1 = new Label();
         super.visitVarInsn(25, 0);
         super.visitFieldInsn(180, "zombie/characters/IsoGameCharacter$XP", "chr", "Lzombie/characters/IsoGameCharacter;");
         super.visitVarInsn(25, 0);
         super.visitVarInsn(25, 1);
         super.visitVarInsn(23, 2);
         this.emitBoolean(this.doBoostMode);
         this.emitBoolean(this.haloMode);
         super.visitMethodInsn(
            184,
            "npcfw/core/NPCProgression",
            "awardShortXPIfPartyAI",
            "(Lzombie/characters/IsoGameCharacter;Lzombie/characters/IsoGameCharacter$XP;Lzombie/characters/skills/PerkFactory$Perk;FZZ)Z",
            false
         );
         super.visitJumpInsn(153, var1);
         super.visitInsn(177);
         super.visitLabel(var1);
         super.visitFrame(3, 0, null, 0, null);
      }

      private void emitBoolean(XPShortOverloadPatch.BooleanMode var1) {
         switch (var1) {
            case TRUE:
               super.visitInsn(4);
               break;
            case FALSE:
               super.visitInsn(3);
               break;
            case INVERT_VAR3:
               super.visitVarInsn(21, 3);
               super.visitInsn(4);
               super.visitInsn(130);
               break;
            case LOAD_VAR4:
               super.visitVarInsn(21, 4);
         }
      }
   }

   private static final class PatchClassVisitor extends ClassVisitor {
      int patched = 0;

      PatchClassVisitor(ClassVisitor var1) {
         super(589824, var1);
      }

      @Override
      public MethodVisitor visitMethod(int var1, String var2, String var3, String var4, String[] var5) {
         MethodVisitor var6 = super.visitMethod(var1, var2, var3, var4, var5);
         if ("AddXP".equals(var2) && "(Lzombie/characters/skills/PerkFactory$Perk;F)V".equals(var3)) {
            this.patched++;
            return new XPShortOverloadPatch.EntryVisitor(var6, XPShortOverloadPatch.BooleanMode.TRUE, XPShortOverloadPatch.BooleanMode.FALSE);
         } else if ("AddXPHaloText".equals(var2) && "(Lzombie/characters/skills/PerkFactory$Perk;F)V".equals(var3)) {
            this.patched++;
            return new XPShortOverloadPatch.EntryVisitor(var6, XPShortOverloadPatch.BooleanMode.TRUE, XPShortOverloadPatch.BooleanMode.TRUE);
         } else if ("AddXP".equals(var2) && "(Lzombie/characters/skills/PerkFactory$Perk;FZ)V".equals(var3)) {
            this.patched++;
            return new XPShortOverloadPatch.EntryVisitor(var6, XPShortOverloadPatch.BooleanMode.INVERT_VAR3, XPShortOverloadPatch.BooleanMode.FALSE);
         } else if ("AddXP".equals(var2) && "(Lzombie/characters/skills/PerkFactory$Perk;FZZ)V".equals(var3)) {
            this.patched++;
            return new XPShortOverloadPatch.EntryVisitor(var6, XPShortOverloadPatch.BooleanMode.INVERT_VAR3, XPShortOverloadPatch.BooleanMode.LOAD_VAR4);
         } else {
            return var6;
         }
      }
   }
}
