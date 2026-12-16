package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class DoorToggleObserverPatch implements ClassFileTransformer {
   private static final String ISO_DOOR = "zombie/iso/objects/IsoDoor";
   private static final String ISO_THUMPABLE = "zombie/iso/objects/IsoThumpable";
   private static final String TOGGLE_DESCRIPTOR = "(Lzombie/characters/IsoGameCharacter;)V";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/iso/objects/IsoDoor".equals(var2) && !"zombie/iso/objects/IsoThumpable".equals(var2)) {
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
            final boolean[] var8 = new boolean[]{false};
            var6.accept(new ClassVisitor(589824, var7) {
               @Override
               public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                  MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                  if ("ToggleDoor".equals(var2x) && "(Lzombie/characters/IsoGameCharacter;)V".equals(var3x)) {
                     var8[0] = true;
                     return new DoorToggleObserverPatch.ToggleVisitor(var6x);
                  } else {
                     return var6x;
                  }
               }
            }, 0);
            if (!var8[0]) {
               throw new IllegalStateException(var2 + ".ToggleDoor signature not found");
            } else {
               System.out.println("[NPCFW] " + var2 + ".ToggleDoor passage observer patched.");
               return var7.toByteArray();
            }
         } catch (Throwable var9) {
            System.out.println("[NPCFW] Door toggle observer patch FAILED for " + var2 + ": " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      }
   }

   private static final class ToggleVisitor extends MethodVisitor {
      private ToggleVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitInsn(int var1) {
         if (var1 == 177) {
            super.visitVarInsn(25, 1);
            super.visitVarInsn(25, 0);
            super.visitMethodInsn(184, "npcfw/nav/NavInteract", "onDoorToggled", "(Lzombie/characters/IsoGameCharacter;Lzombie/iso/IsoObject;)V", false);
         }

         super.visitInsn(var1);
      }
   }
}
