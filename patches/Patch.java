import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import static org.objectweb.asm.Opcodes.*;

public class Patch {
    static final String BASE = "45fa670d92fa26f816955b80b57b76e072bf193d53c56c7060aa06ae9df701c3";
    static final String VM = "se/krka/kahlua/vm/";
    static final String HOOK = "npcfw/patch/CombatManagerPvpPatch";
    static int players, origins, chunks, hooks;

    static byte[] rewrite(byte[] bytes) {
        var reader = new ClassReader(bytes);
        var writer = new ClassWriter(0);
        String type = reader.getClassName();
        reader.accept(new ClassVisitor(ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int a, String n, String d, String s, String[] ex) {
                return new MethodVisitor(ASM9, super.visitMethod(a,n,d,s,ex)) {
                    int previous;
                    boolean iterator;
                    // The NPC check moved into calculateHitData on IsoLivingCharacter.
                    // Leave the unrelated isNpc call in attackCollisionCheck intact.
                    @Override
                    public void visitLdcInsn(Object value) {
                        if (type.equals(HOOK+"$2") && "attackCollisionCheck".equals(value)) {
                            value = "calculateHitData";
                            hooks++;
                        } else if (type.equals(HOOK+"$2$1") && "zombie/characters/IsoGameCharacter".equals(value)) {
                            value = "zombie/characters/IsoLivingCharacter";
                            hooks++;
                        }
                        super.visitLdcInsn(value);
                    }
                    @Override
                    public void visitInsn(int op) {
                        // Retain the match count guard, now one call in calculateHitData.
                        if (type.equals(HOOK) && n.equals("transform") && previous==IALOAD && op==ICONST_2) {
                            op = ICONST_1;
                            hooks++;
                        }
                        previous = op;
                        super.visitInsn(op);
                    }
                    @Override
                    public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
                        if (iterator) {
                            if (op!=INVOKEVIRTUAL || !owner.equals("java/util/ArrayList") ||
                                !name.equals("iterator") || !desc.equals("()Ljava/util/Iterator;"))
                                throw new IllegalStateException("Unexpected player iteration");
                            iterator = false;
                            players++;
                            super.visitMethodInsn(INVOKEINTERFACE,"java/util/List",name,desc,true);
                        } else if (op==INVOKESTATIC && owner.equals("zombie/characters/IsoPlayer")
                                && name.equals("getPlayers") && desc.equals("()Ljava/util/ArrayList;")) {
                            super.visitMethodInsn(op,owner,name,"()Ljava/util/List;",false);
                            iterator = true;
                        } else if (op==INVOKEVIRTUAL && owner.equals("zombie/iso/IsoChunk")
                                && name.equals("updateBuildings") && desc.equals("()V")) {
                            // 42.23 handles buildings in doLoadGridsquare. Discard only the receiver.
                            chunks++;
                            super.visitInsn(POP);
                        } else super.visitMethodInsn(op,owner,name,desc,itf);
                    }
                    @Override
                    public void visitFieldInsn(int op, String owner, String name, String desc) {
                        if (op==GETFIELD && owner.equals(VM+"Prototype") && desc.equals("Ljava/lang/String;")
                                && (name.equals("file") || name.equals("filename"))) {
                            origins++;
                            super.visitFieldInsn(GETFIELD,owner,"origin","L"+VM+"ChunkOrigin;");
                            super.visitMethodInsn(INVOKEVIRTUAL,VM+"ChunkOrigin",name,"()"+desc,false);
                        } else super.visitFieldInsn(op,owner,name,desc);
                    }
                };
            }
        },0);
        return writer.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        var source = Path.of(args[0]);
        if (!HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(source))).equals(BASE))
            throw new IllegalArgumentException("Expected the original v0.3.1 NPCFW.jar");
        var targets = new HashSet<>(List.of(HOOK+".class",HOOK+"$2.class",HOOK+"$2$1.class",
            "npcfw/core/NPCTraitCompatibility.class","npcfw/vehicle/PapaChadVehicleCompatibility.class",
            "npcfw/omni/RemoteWorldAccess.class","npcfw/safehouse/SafehouseSleepSystem.class",
            "npcfw/safehouse/leisure/LeisureTemporaryItemManager.class"));
        try (var jar = new JarFile(source.toFile());
             var out = new JarOutputStream(Files.newOutputStream(Path.of(args[1]), StandardOpenOption.CREATE_NEW))) {
            for (var entry : Collections.list(jar.entries())) {
                String name = entry.getName();
                byte[] bytes;
                try (var in = jar.getInputStream(entry)) { bytes = in.readAllBytes(); }
                if (targets.remove(name)) bytes = rewrite(bytes);
                if (name.equals(JarFile.MANIFEST_NAME)) {
                    var manifest = jar.getManifest();
                    manifest.getMainAttributes().putValue("Project-Remnants-MacOS-Version","v0.3.2");
                    var buf = new ByteArrayOutputStream();
                    manifest.write(buf);
                    bytes = buf.toByteArray();
                }
                var dest = new JarEntry(name);
                dest.setTimeLocal(entry.getTimeLocal());
                out.putNextEntry(dest);
                out.write(bytes);
                out.closeEntry();
            }
        }
        System.out.printf("Player iterations %d, Lua origins %d, chunk calls %d, hook edits %d%n",players,origins,chunks,hooks);
        if (!targets.isEmpty() || players!=3 || origins!=6 || chunks!=1 || hooks!=3)
            throw new IllegalStateException("Unexpected patch count");
    }
}
