import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.Arrays;
import npcfw.core.NPCManager;
import npcfw.core.NPCBootstrap;
import npcfw.data.NPCData;
import npcfw.omni.*;
import npcfw.safehouse.FactionBase;
import npcfw.safehouse.SafehouseManager;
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

   private static void safehouses() throws Exception {
      SafehouseManager houses = SafehouseManager.getInstance();
      Path path = file.resolveSibling("NPCFW_Safehouses.bin");
      Path backup = Path.of(path + ".bak");
      houses.load();
      houses.save();
      byte[] empty = Files.readAllBytes(path);
      require(empty.length == 9 && ByteBuffer.wrap(empty).getInt(4) == 19, "first safehouse save");

      FactionBase base = new FactionBase();
      base.baseId = "home";
      base.areas.add(new FactionBase.Area(0, 0, 2, 2));
      FactionBase.BedAssignment bed = new FactionBase.BedAssignment();
      bed.bedKey = "bed";
      bed.npcId = "first";
      base.bedAssignments.add(bed);
      FactionBase.StorageAssignment box = new FactionBase.StorageAssignment();
      box.key = "box";
      box.name = "v19-only";
      base.storageAssignments.add(box);
      try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(path))) {
         out.writeInt(ByteBuffer.wrap(empty).getInt());
         out.writeInt(18);
         out.writeBoolean(true);
         // v18 storage records end before the UTF name added in v19.
         ByteArrayOutputStream data = new ByteArrayOutputStream();
         base.save(new DataOutputStream(data));
         byte[] body = data.toByteArray();
         int name = new String(body, java.nio.charset.StandardCharsets.ISO_8859_1).indexOf(box.name);
         out.write(body, 0, name - 2);
         out.write(body, name + box.name.length(), body.length - name - box.name.length());
      }
      houses.load();
      require(!houses.isSaveBlocked(), "safehouse load");
      houses.getPlayerBase().name = "Depot";
      byte[] previous = Files.readAllBytes(path);
      Files.createDirectory(backup);
      houses.save();
      require(Arrays.equals(previous, Files.readAllBytes(path)), "backup failure replaced original");
      Files.delete(backup);
      houses.save();
      byte[] good = Files.readAllBytes(path);
      require(ByteBuffer.wrap(good).getInt(4) == 19, "safehouse migration failed");
      require(Arrays.equals(previous, Files.readAllBytes(backup)), "wrong backup");
      houses.load();
      base = houses.getPlayerBase();
      require("Depot".equals(base.name) && base.areas.get(0).maxX == 2
         && "first".equals(base.bedAssignments.get(0).npcId)
         && "box".equals(base.storageAssignments.get(0).key), "lost safehouse assignments");
      System.out.println("PASS safehouse creation, v18 to v19, reload, assignments and backup failure");

      base.name = "x".repeat(70000);
      houses.save();
      require(Arrays.equals(good, Files.readAllBytes(path)), "partial write replaced safehouse");
      for (byte[] bad : new byte[][]{Arrays.copyOf(good, good.length - 1), new byte[9],
            ByteBuffer.wrap(good.clone()).putInt(4, 20).array(), Arrays.copyOf(good, good.length + 1)}) {
         Files.write(path, bad);
         houses.load();
         require(houses.isSaveBlocked(), "unsafe safehouse accepted");
         houses.save();
         require(Arrays.equals(bad, Files.readAllBytes(path)), "damaged safehouse overwritten");
         Files.write(path, good);
         houses.save();
         require(Arrays.equals(good, Files.readAllBytes(path)), "saved without clean reload");
      }
      require(Arrays.equals(previous, Files.readAllBytes(backup)), "lost valid backup");
      houses.load();
      require(!houses.isSaveBlocked(), "clean reload blocked");
      houses.save();
      require(Arrays.equals(good, Files.readAllBytes(backup)), "backup did not rotate");
      System.out.println("PASS safehouse failed write, truncation, header, future version, trailing data and reload");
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

      safehouses();
      Path home = file.resolveSibling("NPCFW_Safehouses.bin");
      byte[] before = Files.readAllBytes(home);
      SafehouseManager.getInstance().getPlayerBase().name = "Changed";
      NPCBootstrap bridge = new NPCBootstrap();
      bridge.npcfwSave(); // Oversized NPC name above still fails serialization.
      require(Arrays.equals(before, Files.readAllBytes(home)), "NPC failure advanced safehouse");
      manager.load();
      bridge.npcfwSave();
      SafehouseManager.getInstance().load();
      require("Changed".equals(SafehouseManager.getInstance().getPlayerBase().name), "retry skipped safehouse");
      System.out.println("PASS S06 NPC failure skips safehouse and retry succeeds");
      Files.write(file, broken);
      OmniRuntime.configure(true, 1, 1, 1);
      require(OmniRuntime.load() && manager.isSaveBlocked(), "Omni import accepted partial data");
      OmniRuntime.saveIfActive();
      require(Files.notExists(file.resolveSibling("NPCFW_Omni.bin")), "unsafe checkpoint");
      require(Arrays.equals(broken, Files.readAllBytes(file)), "Omni changed legacy data");
      System.out.println("PASS blocked first Omni migration");

      OmniRuntime.reset();
      Files.write(file, saved);
      Path house = file.resolveSibling("NPCFW_Safehouses.bin");
      Files.write(house, new byte[0]);
      require(OmniRuntime.load() && SafehouseManager.getInstance().isSaveBlocked(), "unsafe safehouse import");
      OmniRuntime.saveIfActive();
      require(Files.size(house) == 0 && Files.notExists(file.resolveSibling("NPCFW_Omni.bin")), "unsafe Omni save");
      System.out.println("PASS blocked damaged safehouse Omni import");
   }
}
