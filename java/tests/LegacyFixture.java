import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import npcfw.data.NPCData;

// Run with the frozen agent only, never the candidate.
public class LegacyFixture {
   public static void main(String[] args) throws Exception {
      try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(Path.of("legacy.bin")))) {
         out.writeInt(0x4e504346);
         out.writeInt(NPCData.CURRENT_VERSION);
         out.writeInt(3);
         out.writeUTF("");
         for (String id : new String[]{"first", "second", "third"}) {
            NPCData npc = new NPCData(id, id, false);
            npc.characterWorldVersion = 251;
            npc.isDead = true; // Do not spawn a world entity in a headless JVM.
            npc.statsData = new byte[]{1, 2, 3};
            npc.save(out);
         }
      }
   }
}
