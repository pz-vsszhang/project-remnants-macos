package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

public final class RemoteChunkAccessPatch implements ClassFileTransformer {
   private static final String BRIDGE = "npcfw/omni/RemoteWorldAccess";

   @Override
   public byte[] transform(ClassLoader var1, String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      final boolean var6 = "zombie/iso/IsoChunkMap".equals(var2);
      final boolean var7 = "zombie/iso/IsoCell".equals(var2);
      if (!var6 && !var7) {
         return null;
      } else {
         try {
            ClassReader var8 = new ClassReader(var5);
            ClassWriter var9 = new ClassWriter(var8, 1);
            final int[] var10 = new int[6];
            var8.accept(
               new ClassVisitor(589824, var9) {
                  @Override
                  public MethodVisitor visitMethod(int var1, String var2x, String var3x, String var4x, String[] var5x) {
                     MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                     if (var7 && var2x.equals("ConnectNewSquare") && var3x.equals("(Lzombie/iso/IsoGridSquare;Z)Lzombie/iso/IsoGridSquare;")) {
                        var10[5]++;
                        return new MethodVisitor(589824, var6x) {
                           @Override
                           public void visitCode() {
                              super.visitCode();
                              super.visitVarInsn(25, 1);
                              super.visitMethodInsn(184, "npcfw/omni/RemoteWorldAccess", "connectSquare", "(Lzombie/iso/IsoGridSquare;)V", false);
                           }
                        };
                     } else if (!var6 || !var2x.equals("processAllLoadGridSquare") && !var2x.equals("updateInternal")) {
                        if (var7 && var2x.equals("getGridSquare") && var3x.equals("(III)Lzombie/iso/IsoGridSquare;")) {
                           var10[2]++;
                           return new MethodVisitor(589824, var6x) {
                              @Override
                              public void visitInsn(int var1) {
                                 if (var1 == 176) {
                                    super.visitVarInsn(21, 1);
                                    super.visitVarInsn(21, 2);
                                    super.visitVarInsn(21, 3);
                                    super.visitMethodInsn(
                                       184, "npcfw/omni/RemoteWorldAccess", "square", "(Lzombie/iso/IsoGridSquare;III)Lzombie/iso/IsoGridSquare;", false
                                    );
                                 }

                                 super.visitInsn(var1);
                              }
                           };
                        } else if (var7 && var2x.equals("getChunk") && var3x.equals("(II)Lzombie/iso/IsoChunk;")) {
                           var10[3]++;
                           return new MethodVisitor(589824, var6x) {
                              @Override
                              public void visitInsn(int var1) {
                                 if (var1 == 176) {
                                    super.visitVarInsn(21, 1);
                                    super.visitVarInsn(21, 2);
                                    super.visitMethodInsn(184, "npcfw/omni/RemoteWorldAccess", "chunk", "(Lzombie/iso/IsoChunk;II)Lzombie/iso/IsoChunk;", false);
                                 }

                                 super.visitInsn(var1);
                              }
                           };
                        } else if (var7 && var2x.equals("getChunkForGridSquare") && var3x.equals("(III)Lzombie/iso/IsoChunk;")) {
                           var10[4]++;
                           return new MethodVisitor(589824, var6x) {
                              @Override
                              public void visitCode() {
                                 super.visitCode();
                                 Label var1 = new Label();
                                 super.visitVarInsn(21, 1);
                                 super.visitVarInsn(21, 2);
                                 super.visitMethodInsn(184, "npcfw/omni/RemoteWorldAccess", "squareChunk", "(II)Lzombie/iso/IsoChunk;", false);
                                 super.visitInsn(89);
                                 super.visitJumpInsn(198, var1);
                                 super.visitInsn(176);
                                 super.visitLabel(var1);
                                 super.visitFrame(4, 0, null, 1, new Object[]{"zombie/iso/IsoChunk"});
                                 super.visitInsn(87);
                              }
                           };
                        } else {
                           return var6x;
                        }
                     } else {
                        return new MethodVisitor(589824, var6x) {
                           @Override
                           public void visitMethodInsn(int var1, String var2x, String var3x, String var4x, boolean var5x) {
                              if (var2x.equals("zombie/iso/IsoChunkMap") && var3x.equals("setChunkDirect") && var4x.equals("(Lzombie/iso/IsoChunk;Z)Z")) {
                                 super.visitMethodInsn(
                                    184, "npcfw/omni/RemoteWorldAccess", "accept", "(Lzombie/iso/IsoChunkMap;Lzombie/iso/IsoChunk;Z)Z", false
                                 );
                                 var10[0]++;
                              } else if (var2x.equals("zombie/iso/IsoChunk") && var3x.equals("doLoadGridsquare") && var4x.equals("()V")) {
                                 super.visitMethodInsn(184, "npcfw/omni/RemoteWorldAccess", "complete", "(Lzombie/iso/IsoChunk;)V", false);
                                 var10[1]++;
                              } else {
                                 super.visitMethodInsn(var1, var2x, var3x, var4x, var5x);
                              }
                           }
                        };
                     }
                  }
               },
               0
            );
            if ((!var6 || var10[0] == 2 && var10[1] == 2) && (!var7 || var10[2] == 1 && var10[3] == 1 && var10[4] == 1 && var10[5] == 1)) {
               System.setProperty(var6 ? "npcfw.remote.mapPatch" : "npcfw.remote.cellPatch", "true");
               return var9.toByteArray();
            } else {
               throw new IllegalStateException("Unsupported chunk lifecycle signatures");
            }
         } catch (Throwable var11) {
            System.clearProperty(var6 ? "npcfw.remote.mapPatch" : "npcfw.remote.cellPatch");
            System.err.println("[NPCFW] Remote world bridge unavailable: " + var11);
            return null;
         }
      }
   }
}
