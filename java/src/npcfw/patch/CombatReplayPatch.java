package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import npcfw.debug.CombatReplayRecorder;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class CombatReplayPatch implements ClassFileTransformer {
   private static final String RECORDER = "npcfw/ai/combat/CombatObservations";
   private static final String ACTOR = "Lzombie/characters/IsoGameCharacter;";
   private static final String WEAPON = "Lzombie/inventory/types/HandWeapon;";
   private static final String VECTOR = "Lzombie/iso/Vector3;";
   private static final String TARGET = "zombie/CombatManager";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (var2.equals("zombie/characters/BodyDamage/BodyDamage")) {
         return this.wounds(var5);
      } else if (!"zombie/CombatManager".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 1);
            final int[] var8 = new int[4];
            var6.accept(
               new ClassVisitor(589824, var7) {
                  @Override
                  public MethodVisitor visitMethod(int var1, final String var2x, String var3x, String var4x, String[] var5x) {
                     MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                     final boolean var7x = var2x.equals("fireWeapon")
                        && var3x.equals("(Lzombie/inventory/types/HandWeapon;Lzombie/characters/IsoGameCharacter;)V");
                     final boolean var8x = var2x.equals("addTracerEffect")
                        && var3x.equals("(Lzombie/characters/IsoGameCharacter;FFFFLzombie/iso/IsoGridSquare;)V");
                     final boolean var9 = var2x.equals("addTracerEffect") && var3x.equals("(Lzombie/characters/IsoGameCharacter;F)V");
                     if (var7x) {
                        var8[0]++;
                     }

                     if (var8x) {
                        var8[1]++;
                     }

                     if (var9) {
                        var8[2]++;
                     }

                     return new MethodVisitor(589824, var6x) {
                        @Override
                        public void visitCode() {
                           super.visitCode();
                           if (var7x) {
                              this.visitVarInsn(25, 1);
                              this.visitVarInsn(25, 2);
                              this.visitMethodInsn(
                                 184,
                                 "npcfw/ai/combat/CombatObservations",
                                 "shot",
                                 "(Lzombie/inventory/types/HandWeapon;Lzombie/characters/IsoGameCharacter;)V",
                                 false
                              );
                           }

                           if (var8x || var9) {
                              this.visitVarInsn(25, 1);
                              this.visitFieldInsn(178, "zombie/CombatManager", "ballisticsStartPosition", "Lzombie/iso/Vector3;");
                              if (var8x) {
                                 this.visitVarInsn(23, 3);
                                 this.visitVarInsn(23, 4);
                                 this.visitVarInsn(23, 5);
                                 this.visitVarInsn(25, 6);
                                 this.visitMethodInsn(
                                    184,
                                    "npcfw/ai/combat/CombatObservations",
                                    "trace",
                                    "(Lzombie/characters/IsoGameCharacter;Lzombie/iso/Vector3;FFFLzombie/iso/IsoGridSquare;)V",
                                    false
                                 );
                              } else {
                                 this.visitFieldInsn(178, "zombie/CombatManager", "ballisticsDirectionVector", "Lzombie/iso/Vector3;");
                                 this.visitVarInsn(23, 2);
                                 this.visitMethodInsn(
                                    184,
                                    "npcfw/ai/combat/CombatObservations",
                                    "traceRange",
                                    "(Lzombie/characters/IsoGameCharacter;Lzombie/iso/Vector3;Lzombie/iso/Vector3;F)V",
                                    false
                                 );
                              }
                           }
                        }

                        @Override
                        public void visitMethodInsn(int var1, String var2xx, String var3x, String var4x, boolean var5x) {
                           if (var2x.equals("attackCollisionCheck")
                              && var1 == 182
                              && var2xx.equals("zombie/iso/IsoMovingObject")
                              && var3x.equals("Hit")
                              && var4x.equals("(Lzombie/inventory/types/HandWeapon;Lzombie/characters/IsoGameCharacter;FZF)F")) {
                              var8[3]++;
                              super.visitMethodInsn(
                                 184,
                                 "npcfw/ai/combat/CombatObservations",
                                 "hit",
                                 "(Lzombie/iso/IsoMovingObject;Lzombie/inventory/types/HandWeapon;Lzombie/characters/IsoGameCharacter;FZF)F",
                                 false
                              );
                           } else {
                              super.visitMethodInsn(var1, var2xx, var3x, var4x, var5x);
                           }
                        }
                     };
                  }
               },
               0
            );

            for (int var12 : var8) {
               if (var12 != 1) {
                  throw new IllegalStateException("Unsupported native combat recording hooks");
               }
            }

            byte[] var14 = var7.toByteArray();
            CombatReplayRecorder.hooksInstalled();
            return var14;
         } catch (Throwable var13) {
            System.err.println("[NPCFW] Combat replay capture unavailable: " + var13);
            return null;
         }
      }
   }

   private byte[] wounds(byte[] var1) {
      try {
         ClassReader var2 = new ClassReader(var1);
         ClassWriter var3 = new ClassWriter(var2, 1);
         final int[] var4 = new int[]{0};
         var2.accept(
            new ClassVisitor(589824, var3) {
               @Override
               public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                  MethodVisitor var6 = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                  if (var2x.equals("DamageFromWeapon") && var3x.equals("(Lzombie/inventory/types/HandWeapon;I)V")) {
                     var4[0]++;
                     return new MethodVisitor(589824, var6) {
                        @Override
                        public void visitCode() {
                           super.visitCode();
                           this.visitVarInsn(25, 0);
                           this.visitMethodInsn(184, "npcfw/ai/combat/CombatObservations", "beforeWound", "(Lzombie/characters/BodyDamage/BodyDamage;)V", false);
                        }

                        @Override
                        public void visitInsn(int var1) {
                           if (var1 == 177) {
                              this.visitVarInsn(25, 0);
                              this.visitVarInsn(25, 1);
                              this.visitMethodInsn(
                                 184,
                                 "npcfw/ai/combat/CombatObservations",
                                 "afterWound",
                                 "(Lzombie/characters/BodyDamage/BodyDamage;Lzombie/inventory/types/HandWeapon;)V",
                                 false
                              );
                           }

                           super.visitInsn(var1);
                        }
                     };
                  } else {
                     return var6;
                  }
               }
            },
            0
         );
         if (var4[0] != 1) {
            throw new IllegalStateException("Unsupported native weapon injury hook");
         } else {
            return var3.toByteArray();
         }
      } catch (Throwable var5) {
         System.err.println("[NPCFW] Combat injury capture unavailable: " + var5);
         return null;
      }
   }
}
