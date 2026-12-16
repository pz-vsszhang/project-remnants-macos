package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

public final class BaseVehicleExitPatch implements ClassFileTransformer {
   private static final String TARGET = "zombie/vehicles/BaseVehicle";
   private static final String POSITION_DESC = "(Lzombie/characters/IsoGameCharacter;ILjava/lang/String;)V";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/vehicles/BaseVehicle".equals(var2)) {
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
            final boolean[] var8 = new boolean[]{false, false};
            var6.accept(new ClassVisitor(589824, var7) {
               @Override
               public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                  MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                  if ("setCharacterPosition".equals(var2x) && "(Lzombie/characters/IsoGameCharacter;ILjava/lang/String;)V".equals(var3x)) {
                     var8[0] = true;
                     return new BaseVehicleExitPatch.OutsidePositionVisitor(var6x);
                  } else if ("updatePhysics".equals(var2x) && "()V".equals(var3x)) {
                     var8[1] = true;
                     return new BaseVehicleExitPatch.NullPhysicsGuardVisitor(var6x);
                  } else {
                     return var6x;
                  }
               }
            }, 0);
            if (var8[0] && var8[1]) {
               System.out.println("[NPCFW] BaseVehicle exit hook and null-physics guard patched successfully.");
               return var7.toByteArray();
            } else {
               throw new IllegalStateException("BaseVehicle exit or physics signature not found");
            }
         } catch (Throwable var9) {
            System.out.println("[NPCFW] BaseVehicle exit patch FAILED: " + var9.getMessage());
            var9.printStackTrace();
            return null;
         }
      }
   }

   private static final class NullPhysicsGuardVisitor extends MethodVisitor {
      private NullPhysicsGuardVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitCode() {
         super.visitCode();
         Label var1 = new Label();
         super.visitVarInsn(25, 0);
         super.visitFieldInsn(180, "zombie/vehicles/BaseVehicle", "physics", "Lzombie/core/physics/CarController;");
         super.visitJumpInsn(199, var1);
         super.visitInsn(177);
         super.visitLabel(var1);
      }
   }

   private static final class OutsidePositionVisitor extends MethodVisitor {
      private OutsidePositionVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitInsn(int var1) {
         if (var1 == 177) {
            super.visitVarInsn(25, 1);
            super.visitVarInsn(25, 0);
            super.visitVarInsn(25, 3);
            super.visitMethodInsn(
               184,
               "npcfw/vehicle/VehicleAccess",
               "onNativeOutsidePosition",
               "(Lzombie/characters/IsoGameCharacter;Ljava/lang/Object;Ljava/lang/String;)V",
               false
            );
         }

         super.visitInsn(var1);
      }
   }
}
