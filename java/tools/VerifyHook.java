import java.lang.classfile.ClassFile;
import java.lang.classfile.instruction.InvokeInstruction;
import java.util.jar.JarFile;
import npcfw.patch.CombatManagerPvpPatch;

// Exercise the transformer offline. Its targets are strings invisible to member resolution.
public class VerifyHook {
    public static void main(String[] args) throws Exception {
        String owner = "zombie/CombatManager";
        try (var game = new JarFile(args[0]);
             var stream = game.getInputStream(game.getJarEntry(owner+".class"))) {
            var bytes = new CombatManagerPvpPatch().transform(null, owner, null, null, stream.readAllBytes());
            if (bytes == null) throw new IllegalStateException("CombatManager transformer failed");
            int hit=0, faction=0, unchanged=0;
            for (var m : ClassFile.of().parse(bytes).methods()) {
                if (m.code().isEmpty()) continue;
                for (var op : m.code().get()) {
                    if (!(op instanceof InvokeInstruction call)) continue;
                    if (m.methodName().equalsString("calculateHitData") && call.name().equalsString("usesRandomGroundHit")) hit++;
                    if (m.methodName().equalsString("checkPVP") && call.name().equalsString("isHostileCombatPair")) faction++;
                    if (m.methodName().equalsString("attackCollisionCheck") && call.name().equalsString("isNpc")) unchanged++;
                }
            }
            if (hit != 1 || faction != 1 || unchanged != 1) throw new IllegalStateException("Unexpected CombatManager layout");
        }
    }
}
