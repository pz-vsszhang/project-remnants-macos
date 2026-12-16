import java.lang.instrument.ClassFileTransformer;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.jar.JarFile;

// Compare transformer output without opening a game or reading a save.
public class Compare {
    static URLClassLoader loader(String path) throws Exception {
        return new URLClassLoader(new URL[]{Path.of(path).toUri().toURL()}, Compare.class.getClassLoader());
    }
    static byte[] apply(ClassLoader loader, String patch, String name, byte[] bytes) throws Exception {
        var type = Class.forName("npcfw.patch."+patch+"Patch", true, loader);
        var transform = (ClassFileTransformer) type.getConstructor().newInstance();
        return transform.transform(loader,name,null,null,bytes.clone());
    }
    public static void main(String[] args) throws Exception {
        String[] cases = {
            "CombatReplay zombie/CombatManager zombie/characters/BodyDamage/BodyDamage",
            "NPCVisibility zombie/characters/IsoPlayer zombie/characters/IsoGameCharacter zombie/iso/LightingJNI",
            "RemoteChunkAccess zombie/iso/IsoChunkMap zombie/iso/IsoCell",
            "SaveQuitPlayerDB zombie/GameWindow zombie/gameStates/IngameState zombie/savefile/PlayerDB",
            "OmniCreatorCodec zombie/inventory/InventoryItem zombie/iso/IsoObject zombie/entity/GameEntity zombie/vehicles/BaseVehicle zombie/core/skinnedmodel/visual/HumanVisual zombie/core/skinnedmodel/visual/ItemVisual",
            "CombatManagerPvp zombie/CombatManager"
        };
        int count=0;
        try (var base=loader(args[0]); var build=loader(args[1]); var game=new JarFile(args[2])) {
            for (String test : cases) {
                String[] parts=test.split(" ");
                for (int i=1; i<parts.length; i++) {
                    String name=parts[i];
                    try (var input=game.getInputStream(game.getJarEntry(name+".class"))) {
                        byte[] data=input.readAllBytes();
                        byte[] expected=apply(base,parts[0],name,data);
                        byte[] actual=apply(build,parts[0],name,data);
                        if (expected==null || !Arrays.equals(expected,actual))
                            throw new AssertionError(parts[0]+" "+name+" lengths "+(expected==null?-1:expected.length)+" / "+(actual==null?-1:actual.length));
                        count++;
                    }
                }
            }
        }
        System.out.println(count+" identical transformations");
    }
}
