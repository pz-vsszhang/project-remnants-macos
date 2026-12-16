package npcfw.patch;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;

public final class OmniCreatorCodecPatch implements ClassFileTransformer {
   private static final String BRIDGE = "npcfw/omni/creator/OmniPortability";

   @Override
   public byte[] transform(ClassLoader var1, final String var2, Class<?> var3, ProtectionDomain var4, byte[] var5) {
      if (var2 != null && var2.startsWith("zombie/") && !var2.startsWith("zombie/world/WorldDictionary")) {
         ClassReader var6 = new ClassReader(var5);
         ClassWriter var7 = new ClassWriter(var6, 1);
         final boolean[] var8 = new boolean[]{false};
         var6.accept(
            new ClassVisitor(589824, var7) {
               @Override
               public MethodVisitor visitMethod(int var1, final String var2x, String var3x, String var4x, String[] var5x) {
                  MethodVisitor var6x = super.visitMethod(var1, var2x, var3x, var4x, var5x);
                  if ((var1 & 8) != 0
                     || !var3x.startsWith("(Ljava/nio/ByteBuffer;")
                     || (!var2.equals("zombie/inventory/InventoryItem") || !var2x.equals("saveWithSize"))
                        && (!var2.equals("zombie/iso/IsoObject") || !var2x.equals("save"))
                        && (!var2.equals("zombie/entity/GameEntity") || !var2x.equals("saveEntity"))
                        && (!var2.equals("zombie/vehicles/BaseVehicle") || !var2x.equals("save"))
                        && (!var2.equals("zombie/core/skinnedmodel/visual/HumanVisual") || !var2x.equals("save"))
                        && (!var2.equals("zombie/core/skinnedmodel/visual/ItemVisual") || !var2x.equals("save"))) {
                     return !var2x.startsWith("load")
                        ? var6x
                        : new MethodVisitor(589824, var6x) {
                           boolean firstShort = true;

                           @Override
                           public void visitMethodInsn(int var1, String var2xx, String var3x, String var4x, boolean var5x) {
                              if (var2xx.equals("zombie/inventory/InventoryItem") && var3x.equals("setRecordedMediaIndex") && var4x.equals("(S)V")) {
                                 super.visitMethodInsn(184, "npcfw/omni/creator/OmniPortability", "media", "(S)S", false);
                                 var8[0] = true;
                              }

                              if (var2xx.equals("zombie/iso/sprite/IsoSprite")
                                 && var3x.equals("getSprite")
                                 && var4x.equals("(Lzombie/iso/sprite/IsoSpriteManager;I)Lzombie/iso/sprite/IsoSprite;")) {
                                 super.visitMethodInsn(184, "npcfw/omni/creator/OmniPortability", "sprite", var4x, false);
                                 var8[0] = true;
                              } else {
                                 if (var2xx.equals("zombie/world/WorldDictionary")) {
                                    if (var3x.equals("getSpriteNameFromID") && var4x.equals("(I)Ljava/lang/String;")) {
                                       super.visitMethodInsn(184, "npcfw/omni/creator/OmniPortability", "spriteName", var4x, false);
                                       var8[0] = true;
                                       return;
                                    }

                                    String var6x = var3x.startsWith("getItem")
                                       ? "item"
                                       : (var3x.startsWith("getEntity") ? "entity" : (var3x.equals("getObjectNameFromID") ? "object" : null));
                                    String var7x = var4x.startsWith("(S)") ? "S" : (var4x.startsWith("(B)") ? "B" : null);
                                    if (var6x != null && var7x != null && !var2x.equals("loadItem")) {
                                       super.visitMethodInsn(184, "npcfw/omni/creator/OmniPortability", var6x, "(" + var7x + ")" + var7x, false);
                                       var8[0] = true;
                                    }
                                 }

                                 super.visitMethodInsn(var1, var2xx, var3x, var4x, var5x);
                                 if (var2.equals("zombie/inventory/InventoryItem")
                                    && var2x.equals("loadItem")
                                    && var2xx.equals("java/nio/ByteBuffer")
                                    && var3x.equals("getShort")
                                    && var4x.equals("()S")
                                    && this.firstShort) {
                                    this.firstShort = false;
                                    super.visitMethodInsn(184, "npcfw/omni/creator/OmniPortability", "item", "(S)S", false);
                                    var8[0] = true;
                                 }
                              }
                           }

                           @Override
                           public void visitInsn(int var1) {
                              if (var1 == 177 && var2.equals("zombie/iso/IsoWallBloodSplat") && var2x.equals("load")) {
                                 super.visitVarInsn(25, 0);
                                 super.visitMethodInsn(184, "npcfw/omni/creator/OmniPortability", "wallBlood", "(Lzombie/iso/IsoWallBloodSplat;)V", false);
                                 var8[0] = true;
                              }

                              if (var1 == 177 && var2.equals("zombie/iso/objects/IsoWorldInventoryObject") && var2x.equals("load")) {
                                 super.visitVarInsn(25, 0);
                                 super.visitMethodInsn(
                                    184, "npcfw/omni/creator/OmniPortability", "worldItem", "(Lzombie/iso/objects/IsoWorldInventoryObject;)V", false
                                 );
                                 var8[0] = true;
                              }

                              super.visitInsn(var1);
                           }
                        };
                  } else {
                     var8[0] = true;
                     return new MethodVisitor(589824, var6x) {
                        @Override
                        public void visitCode() {
                           super.visitCode();
                           super.visitVarInsn(25, 0);
                           super.visitMethodInsn(184, "npcfw/omni/creator/OmniDependencies", "record", "(Ljava/lang/Object;)V", false);
                        }
                     };
                  }
               }
            },
            0
         );
         if (var2.equals("zombie/inventory/InventoryItem") && var8[0]) {
            System.setProperty("npcfw.creator.itemPatch", "true");
         }

         if (var2.equals("zombie/iso/IsoObject") && var8[0]) {
            System.setProperty("npcfw.creator.objectPatch", "true");
         }

         return var8[0] ? var7.toByteArray() : null;
      } else {
         return null;
      }
   }
}
