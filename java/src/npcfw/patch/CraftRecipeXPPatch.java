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

public final class CraftRecipeXPPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/scripting/entity/components/crafting/CraftRecipe";
   private static final String CHARACTER_DESC = "Lzombie/characters/IsoGameCharacter;";
   private static final String HOOK_OWNER = "npcfw/core/NPCProgression";
   private static final String HOOK_NAME = "awardRecipeXPIfPartyAI";
   private static final String HOOK_DESC = "(Lzombie/scripting/entity/components/crafting/CraftRecipe;Lzombie/characters/IsoGameCharacter;Z)Z";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/scripting/entity/components/crafting/CraftRecipe".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 1);
            CraftRecipeXPPatch.PatchClassVisitor var8 = new CraftRecipeXPPatch.PatchClassVisitor(var7);
            var6.accept(var8, 0);
            if (!var8.patched) {
               return null;
            } else {
               log("[NPCFW] CraftRecipe XP patch applied.");
               return var7.toByteArray();
            }
         } catch (Throwable var9) {
            log("[NPCFW] CraftRecipe XP patch FAILED: " + var9.getMessage());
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

   private static final class EntryVisitor extends MethodVisitor {
      EntryVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitCode() {
         super.visitCode();
         Label var1 = new Label();
         super.visitVarInsn(25, 0);
         super.visitVarInsn(25, 1);
         super.visitVarInsn(21, 2);
         super.visitMethodInsn(
            184,
            "npcfw/core/NPCProgression",
            "awardRecipeXPIfPartyAI",
            "(Lzombie/scripting/entity/components/crafting/CraftRecipe;Lzombie/characters/IsoGameCharacter;Z)Z",
            false
         );
         super.visitJumpInsn(153, var1);
         super.visitInsn(177);
         super.visitLabel(var1);
         super.visitFrame(3, 0, null, 0, null);
      }
   }

   private static final class PatchClassVisitor extends ClassVisitor {
      boolean patched;

      PatchClassVisitor(ClassVisitor var1) {
         super(589824, var1);
      }

      @Override
      public MethodVisitor visitMethod(int var1, String var2, String var3, String var4, String[] var5) {
         MethodVisitor var6 = super.visitMethod(var1, var2, var3, var4, var5);
         if ("addXP".equals(var2) && "(Lzombie/characters/IsoGameCharacter;Z)V".equals(var3)) {
            this.patched = true;
            return new CraftRecipeXPPatch.EntryVisitor(var6);
         } else {
            return var6;
         }
      }
   }
}
