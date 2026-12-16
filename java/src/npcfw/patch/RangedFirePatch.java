package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class RangedFirePatch implements ClassFileTransformer {
   private static final String TARGET = "zombie/CombatManager";
   private static final String SHOT = "(Lzombie/inventory/types/HandWeapon;Lzombie/characters/IsoGameCharacter;)V";
   private static final String WOUND = "npcfw/ai/combat/RangedWoundLocation";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      final boolean var6 = "zombie/characters/BodyDamage/BodyDamage".equals(var2);
      if (!"zombie/CombatManager".equals(var2) && !var6) {
         return null;
      } else {
         ClassReader var7 = new ClassReader(var5);
         ClassWriter var8 = new ClassWriter(var7, 1);
         final int[] var9 = new int[]{0};
         final int[] var10 = new int[]{0};
         final int[] var11 = new int[]{0};
         final int[] var12 = new int[]{0};
         final int[] var13 = new int[]{0};
         final int[] var14 = new int[]{0};
         final int[] var15 = new int[]{0};
         var7.accept(
            new ClassVisitor(589824, var8) {
               @Override
               public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                  MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                  if (var6) {
                     if (var2x.equals("DamageFromWeapon") && var3x.equals("(Lzombie/inventory/types/HandWeapon;I)V")) {
                        var13[0]++;
                        return new MethodVisitor(589824, var6x) {
                           @Override
                           public void visitCode() {
                              super.visitCode();
                              this.visitVarInsn(25, 0);
                              this.visitVarInsn(25, 1);
                              this.visitVarInsn(21, 2);
                              this.visitMethodInsn(
                                 184,
                                 "npcfw/ai/combat/RangedWoundLocation",
                                 "woundPart",
                                 "(Lzombie/characters/BodyDamage/BodyDamage;Lzombie/inventory/types/HandWeapon;I)I",
                                 false
                              );
                              this.visitVarInsn(54, 2);
                           }

                           @Override
                           public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                              if (var1 == 182
                                 && var2x.equals("zombie/characters/BodyDamage/BodyDamage")
                                 && var3x.equals("applyDamageFromWeapon")
                                 && var4x.equals("(IFIF)V")) {
                                 var14[0]++;
                                 super.visitMethodInsn(
                                    184, "npcfw/ai/combat/RangedWoundLocation", "applyDamage", "(Lzombie/characters/BodyDamage/BodyDamage;IFIF)V", false
                                 );
                              } else {
                                 super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
                              }
                           }
                        };
                     } else {
                        return var6x;
                     }
                  } else if (var2x.equals("attackCollisionCheck")) {
                     return new MethodVisitor(589824, var6x) {
                        @Override
                        public void visitCode() {
                           super.visitCode();
                           this.visitMethodInsn(184, "npcfw/ai/combat/RangedWoundLocation", "clearPending", "()V", false);
                        }
                     };
                  } else if (var2x.equals("applyRangeHitLocationDamage")) {
                     return new MethodVisitor(589824, var6x) {
                        @Override
                        public void visitMethodInsn(int var1, String var2, String var3, String var4, boolean var5) {
                           if (var1 == 184 && var2.equals("zombie/core/physics/RagdollBodyPart") && var3.equals("getBodyPartType") && var4.equals("(I)I")) {
                              var15[0]++;
                              this.visitVarInsn(25, 1);
                              super.visitMethodInsn(184, "npcfw/ai/combat/RangedWoundLocation", "bodyPart", "(ILzombie/characters/IsoGameCharacter;)I", false);
                           } else {
                              super.visitMethodInsn(var1, var2, var3, var4, var5);
                           }
                        }
                     };
                  } else if (var2x.equals("processHit")
                     && var3x.equals("(Lzombie/inventory/types/HandWeapon;Lzombie/characters/IsoGameCharacter;Lzombie/characters/IsoGameCharacter;)I")) {
                     var13[0]++;
                     return new MethodVisitor(589824, var6x) {
                        @Override
                        public void visitInsn(int var1) {
                           if (var1 == 172) {
                              this.visitVarInsn(25, 1);
                              this.visitVarInsn(25, 2);
                              this.visitVarInsn(25, 3);
                              this.visitMethodInsn(
                                 184,
                                 "npcfw/ai/combat/RangedWoundLocation",
                                 "resolved",
                                 "(ILzombie/inventory/types/HandWeapon;Lzombie/characters/IsoGameCharacter;Lzombie/characters/IsoGameCharacter;)I",
                                 false
                              );
                           }

                           super.visitInsn(var1);
                        }
                     };
                  } else if (var2x.equals("calculateHitChanceData")
                     && var3x.equals(
                        "(Lzombie/characters/IsoGameCharacter;Lzombie/inventory/types/HandWeapon;Lzombie/iso/IsoMovingObject;F)Lzombie/CombatManager$HitChanceData;"
                     )) {
                     var11[0]++;
                     var12[0]++;
                     return new MethodVisitor(589824, var6x) {
                        private boolean maximumChance;

                        @Override
                        public void visitFieldInsn(int var1, String var2x, String var3x, String var4x) {
                           this.maximumChance = var1 == 178 && var2x.equals("zombie/combat/CombatConfigKey") && var3x.equals("MAXIMUM_TO_HIT_CHANCE");
                           super.visitFieldInsn(var1, var2x, var3x, var4x);
                        }

                        @Override
                        public void visitMethodInsn(int var1, String var2, String var3, String var4, boolean var5) {
                           super.visitMethodInsn(var1, var2, var3, var4, var5);
                           if (this.maximumChance && var1 == 184 && var2.equals("zombie/core/math/PZMath") && var3.equals("clamp") && var4.equals("(FFF)F")) {
                              super.visitVarInsn(25, 1);
                              super.visitVarInsn(25, 2);
                              super.visitMethodInsn(
                                 184,
                                 "npcfw/ai/combat/RangedFireControl",
                                 "hitChance",
                                 "(FLzombie/characters/IsoGameCharacter;Lzombie/inventory/types/HandWeapon;)F",
                                 false
                              );
                              var10[0]++;
                           }

                           this.maximumChance = this.maximumChance
                              && var2.equals("zombie/combat/CombatConfig")
                              && var3.equals("get")
                              && var4.equals("(Lzombie/combat/CombatConfigKey;)F");
                        }
                     };
                  } else if (var2x.equals("calculateHitChanceData")
                     && var3x.equals(
                        "(Lzombie/characters/IsoGameCharacter;Lzombie/inventory/types/HandWeapon;Lzombie/network/fields/hit/HitInfo;)Lzombie/CombatManager$HitChanceData;"
                     )) {
                     var11[0]++;
                     return new MethodVisitor(589824, var6x) {
                        @Override
                        public void visitFieldInsn(int var1, String var2, String var3, String var4) {
                           if (var1 == 181 && var2.equals("zombie/CombatManager$HitChanceData") && var3.equals("hitChance") && var4.equals("F")) {
                              super.visitVarInsn(25, 1);
                              super.visitVarInsn(25, 2);
                              super.visitMethodInsn(
                                 184,
                                 "npcfw/ai/combat/RangedFireControl",
                                 "hitChance",
                                 "(FLzombie/characters/IsoGameCharacter;Lzombie/inventory/types/HandWeapon;)F",
                                 false
                              );
                              var10[0]++;
                           }

                           super.visitFieldInsn(var1, var2, var3, var4);
                        }
                     };
                  } else if (var2x.equals("fireWeapon") && var3x.equals("(Lzombie/inventory/types/HandWeapon;Lzombie/characters/IsoGameCharacter;)V")) {
                     var9[0]++;
                     return new MethodVisitor(589824, var6x) {
                        @Override
                        public void visitInsn(int var1) {
                           if (var1 == 177) {
                              super.visitVarInsn(25, 1);
                              super.visitVarInsn(25, 2);
                              super.visitMethodInsn(
                                 184,
                                 "npcfw/ai/combat/RangedFireControl",
                                 "nativeShot",
                                 "(Lzombie/inventory/types/HandWeapon;Lzombie/characters/IsoGameCharacter;)V",
                                 false
                              );
                           }

                           super.visitInsn(var1);
                        }
                     };
                  } else {
                     return var6x;
                  }
               }
            },
            0
         );
         if (var13[0] != 1) {
            throw new IllegalStateException("Native firearm wound signature changed");
         } else if (var6) {
            if (var14[0] != 1) {
               throw new IllegalStateException("Native firearm damage signature changed");
            } else {
               return var8.toByteArray();
            }
         } else if (var9[0] != 1) {
            throw new IllegalStateException("Native firearm acknowledgement signature changed");
         } else if (var15[0] != 1) {
            throw new IllegalStateException("Native firearm armor location signature changed");
         } else if (var11[0] == 1 && var10[0] == (var12[0] == 1 ? 1 : 3)) {
            return var8.toByteArray();
         } else {
            throw new IllegalStateException("Native hit chance calculation changed");
         }
      }
   }
}
