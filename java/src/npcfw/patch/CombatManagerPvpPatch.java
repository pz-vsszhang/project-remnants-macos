package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import npcfw.ai.combat.CombatTactics;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.core.skinnedmodel.animation.AnimationPlayer;

public final class CombatManagerPvpPatch implements ClassFileTransformer {
   private static final String TARGET_CLASS = "zombie/CombatManager";
   private static final String CHECK_PVP_DESCRIPTOR_OLD = "(Lzombie/iso/IsoMovingObject;Lzombie/iso/IsoMovingObject;)Z";
   private static final String CHECK_PVP_DESCRIPTOR_NEW = "(Lzombie/iso/IsoMovingObject;Lzombie/iso/IsoMovingObject;Z)Z";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (var2 != null && "zombie/CombatManager".equals(var2)) {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 2) {
               @Override
               protected String getCommonSuperClass(String var1, String var2x) {
                  return "java/lang/Object";
               }
            };
            final boolean[] var8 = new boolean[]{false};
            final int[] var9 = new int[]{0, 0};
            var6.accept(
               new ClassVisitor(589824, var7) {
                  @Override
                  public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                     MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                     if ("calculateHitData".equals(var2x)) {
                        var9[1]++;
                        return new MethodVisitor(589824, var6x) {
                           @Override
                           public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                              if (var1 == 182
                                 && var2x.equals("zombie/characters/IsoLivingCharacter")
                                 && var3x.equals("isNpc")
                                 && var4x.equals("()Z")
                                 && var9[0]++ == 0) {
                                 super.visitMethodInsn(
                                    184, "npcfw/patch/CombatManagerPvpPatch", "usesRandomGroundHit", "(Lzombie/characters/IsoGameCharacter;)Z", false
                                 );
                              } else {
                                 super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
                              }
                           }
                        };
                     } else if (!"checkPVP".equals(var2x)
                        || !"(Lzombie/iso/IsoMovingObject;Lzombie/iso/IsoMovingObject;)Z".equals(var3x)
                           && !"(Lzombie/iso/IsoMovingObject;Lzombie/iso/IsoMovingObject;Z)Z".equals(var3x)) {
                        return var6x;
                     } else {
                        var8[0] = true;
                        return new CombatManagerPvpPatch.CheckPvpVisitor(var6x);
                     }
                  }
               },
               0
            );
            if (!var8[0]) {
               throw new IllegalStateException("CombatManager.checkPVP signature not found");
            } else if (var9[1] > 0 && var9[0] != 1) {
               throw new IllegalStateException("Unsupported ground-hit collision gates");
            } else {
               System.out.println("[NPCFW] CombatManager.checkPVP patched.");
               return var7.toByteArray();
            }
         } catch (Throwable var10) {
            System.out.println("[NPCFW] CombatManager.checkPVP patch FAILED: " + var10.getMessage());
            var10.printStackTrace();
            return null;
         }
      } else {
         return null;
      }
   }

   public static boolean usesRandomGroundHit(IsoGameCharacter var0) {
      if (!var0.isNpc()) {
         return false;
      } else if (var0 instanceof IsoPlayer && CombatTactics.autonomous((IsoPlayer)var0) && var0.isAimAtFloor() && ((IsoPlayer)var0).isDoShove()) {
         IsoGameCharacter var1 = ((IsoPlayer)var0).targetOnGround;
         if (!(var1 instanceof IsoZombie)) {
            return true;
         } else {
            try {
               AnimationPlayer var2 = var1.getAnimationPlayer();
               return var2 == null || !var2.isReady() || var2.getSkinningBoneIndex("Bip01_Head", -1) < 0;
            } catch (RuntimeException var3) {
               return true;
            }
         }
      } else {
         return true;
      }
   }

   private static final class CheckPvpVisitor extends MethodVisitor {
      CheckPvpVisitor(MethodVisitor var1) {
         super(589824, var1);
      }

      @Override
      public void visitCode() {
         super.visitCode();
         Label var1 = new Label();
         super.visitVarInsn(25, 0);
         super.visitVarInsn(25, 1);
         super.visitMethodInsn(184, "npcfw/ai/NPCFactionRelations", "isHostileCombatPair", "(Lzombie/iso/IsoMovingObject;Lzombie/iso/IsoMovingObject;)Z", false);
         super.visitJumpInsn(153, var1);
         super.visitInsn(4);
         super.visitInsn(172);
         super.visitLabel(var1);
         super.visitFrame(3, 0, null, 0, null);
      }
   }
}
