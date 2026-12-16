package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.WeakHashMap;
import npcfw.ai.combat.RangedCoverGeometry;
import npcfw.core.IsoNPC;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import zombie.GameTime;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoMovingObject;

public final class NPCVisibilityPatch implements ClassFileTransformer {
   private static final String HOOK = "npcfw/patch/NPCVisibilityPatch";
   private static final WeakHashMap<IsoNPC, NPCVisibilityPatch.Sight[]> SIGHT = new WeakHashMap<>();
   private static final WeakHashMap<IsoPlayer, Float> CONES = new WeakHashMap<>();

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      final boolean var6 = "zombie/characters/IsoPlayer".equals(var2);
      final boolean var7 = "zombie/iso/LightingJNI".equals(var2);
      if (!var6 && !var7 && !"zombie/characters/IsoGameCharacter".equals(var2)) {
         return null;
      } else {
         try {
            ClassReader var8 = new ClassReader(var5);
            ClassWriter var9 = new ClassWriter(var8, 1);
            final int[] var10 = new int[]{0};
            var8.accept(
               new ClassVisitor(589824, var9) {
                  @Override
                  public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                     MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                     if (var7) {
                        return "calculateVisionCone".equals(var2x) && "(Lzombie/characters/IsoGameCharacter;)F".equals(var3x)
                           ? new MethodVisitor(589824, var6x) {
                              @Override
                              public void visitInsn(int var1) {
                                 if (var1 == 174) {
                                    super.visitInsn(89);
                                    super.visitVarInsn(25, 0);
                                    super.visitMethodInsn(
                                       184, "npcfw/patch/NPCVisibilityPatch", "rememberCone", "(FLzombie/characters/IsoGameCharacter;)V", false
                                    );
                                    var10[0]++;
                                 }

                                 super.visitInsn(var1);
                              }
                           }
                           : var6x;
                     } else {
                        return (
                              var6
                                 ? "updateLOS".equals(var2x) && "()V".equals(var3x)
                                 : "TestIfSeen".equals(var2x) && "(ILzombie/characters/IsoPlayer;)Z".equals(var3x)
                           )
                           ? new MethodVisitor(589824, var6x) {
                              @Override
                              public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                                 super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
                                 if (var1 == 182
                                    && "zombie/iso/IsoGridSquare".equals(var2x)
                                    && "(I)Z".equals(var4x)
                                    && ("isCouldSee".equals(var3x) || "isCanSee".equals(var3x) || "getCanSee".equals(var3x))) {
                                    super.visitVarInsn(25, var6 ? 0 : 2);
                                    super.visitVarInsn(25, var6 ? 10 : 0);
                                    super.visitInsn("isCouldSee".equals(var3x) ? 3 : 4);
                                    super.visitMethodInsn(
                                       184,
                                       "npcfw/patch/NPCVisibilityPatch",
                                       "visiblePart",
                                       "(ZLzombie/characters/IsoPlayer;Lzombie/iso/IsoMovingObject;Z)Z",
                                       false
                                    );
                                    var10[0]++;
                                 }
                              }
                           }
                           : var6x;
                     }
                  }
               },
               0
            );
            if (var10[0] != (var7 ? 1 : (var6 ? 3 : 2))) {
               throw new IllegalStateException("Unexpected visibility hooks: " + var10[0]);
            } else {
               System.out.println("[NPCFW] NPC partial visibility patched: " + var2);
               return var9.toByteArray();
            }
         } catch (Throwable var11) {
            System.err.println("[NPCFW] NPC partial visibility patch failed: " + var11);
            return null;
         }
      }
   }

   public static void rememberCone(float var0, IsoGameCharacter var1) {
      if (var1 instanceof IsoPlayer && Float.isFinite(var0)) {
         synchronized (CONES) {
            CONES.put((IsoPlayer)var1, var0);
         }
      }
   }

   public static boolean visiblePart(boolean var0, IsoPlayer var1, IsoMovingObject var2, boolean var3) {
      if (!var0 && var2 instanceof IsoNPC && var1 != null && var1 != var2) {
         try {
            if (var2.getCurrentSquare() != null && var1.getCurrentSquare() != null) {
               float var4 = (float)Math.hypot(var2.getX() - var1.getX(), var2.getY() - var1.getY());
               if (var4 > GameTime.getInstance().getViewDist()) {
                  return false;
               } else {
                  if (var3) {
                     Float var5;
                     synchronized (CONES) {
                        var5 = CONES.get(var1);
                     }

                     if (var5 == null || var1.getDotWithForwardDirection(var2.getX(), var2.getY()) < -var5) {
                        return false;
                     }
                  }

                  int var18 = var1.getPlayerNum();
                  if (var18 >= 0 && var18 < 4) {
                     IsoNPC var19 = (IsoNPC)var2;
                     long var7 = System.currentTimeMillis();
                     synchronized (SIGHT) {
                        NPCVisibilityPatch.Sight[] var10 = SIGHT.computeIfAbsent(var19, var0x -> new NPCVisibilityPatch.Sight[4]);
                        NPCVisibilityPatch.Sight var11 = var10[var18];
                        if (var11 == null) {
                           var10[var18] = var11 = new NPCVisibilityPatch.Sight();
                        }

                        float var12 = var1.getZ() + RangedCoverGeometry.bodyHeight(var1);
                        float var13 = var2.getZ() + RangedCoverGeometry.bodyHeight(var2);
                        if (var11.observer != var1
                           || var7 >= var11.until
                           || var11.ox != var1.getX()
                           || var11.oy != var1.getY()
                           || var11.eye != var12
                           || var11.tx != var2.getX()
                           || var11.ty != var2.getY()
                           || var11.height != var13) {
                           var11.observer = var1;
                           var11.until = var7 + 50L;
                           var11.ox = var1.getX();
                           var11.oy = var1.getY();
                           var11.eye = var12;
                           var11.tx = var2.getX();
                           var11.ty = var2.getY();
                           var11.height = var13;
                           var11.visible = RangedCoverGeometry.canSee(var1, var2);
                        }

                        return var11.visible;
                     }
                  } else {
                     return false;
                  }
               }
            } else {
               return false;
            }
         } catch (RuntimeException var17) {
            return false;
         }
      } else {
         return var0;
      }
   }

   private static final class Sight {
      IsoPlayer observer;
      long until;
      float ox;
      float oy;
      float eye;
      float tx;
      float ty;
      float height;
      boolean visible;
   }
}
