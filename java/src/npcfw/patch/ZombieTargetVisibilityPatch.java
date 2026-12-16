package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import npcfw.ai.combat.CombatTactics;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import zombie.GameTime;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.iso.IsoGridSquare;
import zombie.iso.LosUtil;
import zombie.iso.LosUtil.TestResults;

public final class ZombieTargetVisibilityPatch implements ClassFileTransformer {
   private static final String TARGET = "zombie/characters/IsoZombie";
   private static final String PATCH = "npcfw/patch/ZombieTargetVisibilityPatch";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (!"zombie/characters/IsoZombie".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var6 = new ClassReader(var5);
            ClassWriter var7 = new ClassWriter(var6, 1);
            final int[] var8 = new int[]{0, 0};
            var6.accept(
               new ClassVisitor(589824, var7) {
                  @Override
                  public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                     MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                     if ("postUpdateInternal".equals(var2x) && "()V".equals(var3x)) {
                        return new MethodVisitor(589824, var6x) {
                           @Override
                           public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                              super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
                              if (var1 == 182 && "zombie/characters/IsoZombie".equals(var2x) && "isTargetVisible".equals(var3x) && "()Z".equals(var4x)) {
                                 super.visitInsn(89);
                                 super.visitVarInsn(25, 0);
                                 super.visitMethodInsn(
                                    184, "npcfw/patch/ZombieTargetVisibilityPatch", "advanceNpcSight", "(ZLzombie/characters/IsoZombie;)V", false
                                 );
                                 var8[1]++;
                              }
                           }
                        };
                     } else if ("isTargetVisible".equals(var2x) && "()Z".equals(var3x)) {
                        var8[0]++;
                        return new MethodVisitor(589824, var6x) {
                           @Override
                           public void visitCode() {
                              super.visitCode();
                              Label var1x = new Label();
                              super.visitVarInsn(25, 0);
                              super.visitMethodInsn(184, "npcfw/patch/ZombieTargetVisibilityPatch", "usesNpcSight", "(Lzombie/characters/IsoZombie;)Z", false);
                              super.visitJumpInsn(153, var1x);
                              super.visitVarInsn(25, 0);
                              super.visitMethodInsn(184, "npcfw/patch/ZombieTargetVisibilityPatch", "canSeeNpc", "(Lzombie/characters/IsoZombie;)Z", false);
                              super.visitInsn(172);
                              super.visitLabel(var1x);
                              super.visitFrame(3, 0, null, 0, null);
                           }
                        };
                     } else {
                        return var6x;
                     }
                  }
               },
               0
            );
            if (var8[0] == 1 && var8[1] == 1) {
               System.out.println("[NPCFW] Zombie NPC target visibility patched successfully.");
               return var7.toByteArray();
            } else {
               throw new IllegalStateException("IsoZombie target sight hooks not found");
            }
         } catch (Throwable var9) {
            System.err.println("[NPCFW] Zombie NPC target visibility patch failed: " + var9);
            return null;
         }
      }
   }

   public static boolean usesNpcSight(IsoZombie var0) {
      return var0.getTarget() instanceof IsoPlayer && CombatTactics.autonomous((IsoPlayer)var0.getTarget());
   }

   public static boolean canSeeNpc(IsoZombie var0) {
      IsoGridSquare var1 = var0.getCurrentSquare();
      IsoGridSquare var2 = var0.getTarget() != null ? var0.getTarget().getCurrentSquare() : null;
      if (var1 == null || var2 == null || var0.getCell() == null) {
         return false;
      } else if (var1 == var2) {
         return true;
      } else {
         TestResults var3 = LosUtil.lineClear(var0.getCell(), var1.getX(), var1.getY(), var1.getZ(), var2.getX(), var2.getY(), var2.getZ(), false);
         return var3 != TestResults.Blocked && var3 != TestResults.ClearThroughClosedDoor;
      }
   }

   public static void advanceNpcSight(boolean var0, IsoZombie var1) {
      if (var0 && usesNpcSight(var1)) {
         var1.setTargetSeenTime(var1.getTargetSeenTime() + GameTime.getInstance().getRealworldSecondsSinceLastUpdate());
      }
   }
}
