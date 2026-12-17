import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.Arrays;
import npcfw.core.NPCManager;
import npcfw.data.NPCData;
import npcfw.omni.*;
import zombie.ZomboidFileSystem;
import zombie.core.Core;
import zombie.core.GameMode;
import zombie.iso.IsoWorld;

public class SaveRegression {
   private static final NPCManager manager = NPCManager.getInstance();
   private static Path file;

   private static void require(boolean condition, String message) {
      if (!condition) throw new AssertionError(message);
   }

   private static void protectedLoad(String label, byte[] bytes) throws Exception {
      Files.write(file, bytes);
      NPCData original = manager.getNPCData("first");
      manager.load();
      require(manager.isSaveBlocked(), label + " was accepted");
      require(manager.getNPCData("first") == original, label + " changed live records");
      manager.save();
      require(Arrays.equals(bytes, Files.readAllBytes(file)), label + " was overwritten");
      System.out.println("PASS protected " + label);
   }

   public static void main(String[] args) throws Exception {
      Path dir = Files.createTempDirectory(Path.of("").toAbsolutePath(), "profile");
      ZomboidFileSystem fs = ZomboidFileSystem.instance;
      fs.setCacheDir(dir.toString());
      Core.getInstance().setGameMode(GameMode.SANDBOX);
      Core.gameSaveWorld("Synthetic");
      file = fs.getFileInCurrentSave("NPCFW_Data.bin").getCanonicalFile().toPath();
      require(file.startsWith(dir.toRealPath()), "outside isolated profile");
      Files.createDirectories(file.getParent());
      byte[] legacy = Files.readAllBytes(Path.of("legacy.bin"));
      require(ByteBuffer.wrap(legacy).getInt(4) == 27, "legacy version");
      Files.write(file, legacy);
      manager.load();
      NPCData npc = manager.getNPCData("first");
      require(!manager.isSaveBlocked() && npc != null && manager.getNPCData("third") != null, "legacy load");
      require(npc.inventoryVersion() == 251, "legacy inventory version");
      WorldState.Actor actor = new WorldState.Actor(npc);
      WorldInventory.get(actor);
      WorldInventory.store(actor);
      int current = IsoWorld.getWorldVersion();
      require(current != 251 && npc.characterWorldVersion == 251 && npc.inventoryVersion() == current, "mixed versions");
      manager.save();
      byte[] saved = Files.readAllBytes(file);
      require(ByteBuffer.wrap(saved).getInt(4) == NPCData.CURRENT_VERSION, "version");
      require(Arrays.equals(legacy, Files.readAllBytes(Path.of(file + ".pre-v28"))), "migration backup");
      manager.load();
      NPCData restored = manager.getNPCData("first");
      require(!manager.isSaveBlocked() && restored != npc && manager.getNPCData("second") != null, "reload");
      require(restored.inventoryVersion() == current && restored.characterWorldVersion == 251, "version round trip");
      require(Arrays.equals(restored.statsData, new byte[]{1,2,3}), "old character changed");
      WorldInventory.invalidate(restored.npcId);
      WorldInventory.get(new WorldState.Actor(restored));
      manager.save();
      require(Arrays.equals(saved, Files.readAllBytes(Path.of(file + ".bak"))), "previous save");
      System.out.println("PASS v27 -> v28, remote inventory " + current + ", character 251, reload and backups");

      byte[] broken = legacy.clone();
      DataInputStream in = new DataInputStream(new ByteArrayInputStream(legacy));
      in.skipNBytes(14);
      NPCData.load(in, 27);
      int second = legacy.length - in.available();
      ByteBuffer.wrap(broken).putShort(second, (short)-1);
      byte[] duplicate = legacy.clone();
      NPCData.load(in, 27);
      int third = legacy.length - in.available();
      System.arraycopy(legacy, 14, duplicate, third, 7); // UTF length plus "first" in place of "third"
      protectedLoad("duplicate NPC", duplicate);
      protectedLoad("bad second record", broken);
      protectedLoad("truncated", Arrays.copyOf(legacy, legacy.length - 1));
      protectedLoad("future version", ByteBuffer.wrap(legacy.clone()).putInt(4, 999).array());
      protectedLoad("negative count", ByteBuffer.wrap(legacy.clone()).putInt(8, -1).array());
      protectedLoad("trailing bytes", Arrays.copyOf(legacy, legacy.length + 1));
      byte[] flipped = saved.clone();
      flipped[23] ^= 1; // Change a display name byte without breaking record structure.
      protectedLoad("checksum", flipped);
      require(Arrays.equals(legacy, Files.readAllBytes(Path.of(file + ".pre-v28"))), "migration backup changed");
      require(Arrays.equals(saved, Files.readAllBytes(Path.of(file + ".bak"))), "backup changed");
      Files.write(file, saved);
      manager.load();
      require(!manager.isSaveBlocked() && manager.getNPCData("third") != null, "clean reload");
      manager.getNPCData("first").displayName = "x".repeat(70000);
      manager.save();
      require(Arrays.equals(saved, Files.readAllBytes(file)), "failed write replaced original");
      require(WorldInventory.encode(buffer -> buffer.put(new byte[65536])).length == 65536, "large inventory");
      System.out.println("PASS failed serialization and 64 KiB inventory");

      Files.write(file, broken);
      OmniRuntime.configure(true, 1, 1, 1);
      require(OmniRuntime.load() && manager.isSaveBlocked(), "Omni import accepted partial data");
      OmniRuntime.saveIfActive();
      require(Files.notExists(file.resolveSibling("NPCFW_Omni.bin")), "unsafe checkpoint");
      require(Arrays.equals(broken, Files.readAllBytes(file)), "Omni changed legacy data");
      System.out.println("PASS blocked first Omni migration");
   }
}
