package npcfw.core;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.CheckedOutputStream;
import npcfw.data.NPCData;

/** Standalone NPC records. Omni owns its own checkpoint envelope. */
final class NPCSaveFile {
   private static final int MAGIC = 0x4e504346;
   private static final int MAX_RECORDS = 10000;
   final Map<String, NPCData> records = new LinkedHashMap<>();
   private int version;
   String controlledId;

   static NPCSaveFile read(Path file) throws IOException {
      NPCSaveFile result = new NPCSaveFile();
      CRC32 checksum = new CRC32();
      try (DataInputStream in = new DataInputStream(new CheckedInputStream(
              new BufferedInputStream(Files.newInputStream(file)), checksum))) {
         int header = in.readInt();
         result.version = header == MAGIC ? in.readInt() : 1;
         NPCData.checkVersion(result.version);
         int count = header == MAGIC ? in.readInt() : header;
         if (count < 0 || count > MAX_RECORDS) throw new IOException("Invalid NPC count: " + count);
         result.controlledId = result.version >= 4 ? in.readUTF() : "";
         for (int i = 0; i < count; i++) {
            NPCData record = NPCData.load(in, result.version);
            if (result.records.put(record.npcId, record) != null) throw new IOException("Duplicate NPC identity");
         }
         if (result.version >= 28 && (int)checksum.getValue() != in.readInt())
            throw new IOException("NPC save checksum mismatch");
         if (in.read() != -1) throw new IOException("Unexpected trailing NPC data");
      }
      return result;
   }

   static void write(Path file, String controlledId, Collection<NPCData> records) throws IOException {
      if (records.size() > MAX_RECORDS) throw new IOException("Too many NPCs");
      Path staged = Files.createTempFile(file.getParent(), "NPCFW_Data.", ".tmp");
      try {
         CRC32 checksum = new CRC32();
         try (FileOutputStream stream = new FileOutputStream(staged.toFile());
              DataOutputStream out = new DataOutputStream(new CheckedOutputStream(new BufferedOutputStream(stream), checksum))) {
            out.writeInt(MAGIC);
            out.writeInt(NPCData.CURRENT_VERSION);
            out.writeInt(records.size());
            out.writeUTF(controlledId);
            for (NPCData npc : records) npc.save(out);
            out.writeInt((int)checksum.getValue());
            out.flush();
            stream.getFD().sync();
         }
         // Check the serialized records before rotating either copy.
         read(staged);
         if (!Files.notExists(file)) {
            int previous = read(file).version;
            String suffix = previous < NPCData.CURRENT_VERSION ? ".pre-v" + NPCData.CURRENT_VERSION : ".bak";
            Path backup = file.resolveSibling(file.getFileName() + suffix);
            Path copy = Files.createTempFile(file.getParent(), "NPCFW_backup.", ".tmp");
            try {
               Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
               replace(copy, backup);
            } finally {
               Files.deleteIfExists(copy);
            }
         }
         replace(staged, file);
      } finally {
         Files.deleteIfExists(staged);
      }
   }

   private static void replace(Path source, Path target) throws IOException {
      Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
   }
}
