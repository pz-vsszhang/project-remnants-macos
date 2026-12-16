package npcfw.omni;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.CRC32;

public final class AtomicCheckpoint {
   private static final int MAGIC = 1314345777;
   private static final int LIMIT = 268435456;
   public final long generation;
   public final byte[] payload;

   public AtomicCheckpoint(long var1, byte[] var3) {
      this.generation = var1;
      this.payload = var3;
   }

   public static AtomicCheckpoint read(Path var0) throws IOException {
      AtomicCheckpoint var1 = null;
      boolean var2 = false;

      for (String var6 : new String[]{"", ".wal", ".previous"}) {
         Path var7 = Path.of(var0.toString() + var6);
         if (Files.exists(var7)) {
            var2 = true;

            try (DataInputStream var8 = new DataInputStream(new BufferedInputStream(Files.newInputStream(var7)))) {
               if (var8.readInt() == 1314345777 && var8.readInt() == 1) {
                  long var9 = var8.readLong();
                  long var11 = var8.readLong();
                  int var13 = var8.readInt();
                  if (var13 >= 0 && var13 <= 268435456 && Files.size(var7) == 28L + var13) {
                     byte[] var14 = new byte[var13];
                     var8.readFully(var14);
                     CRC32 var15 = new CRC32();
                     var15.update(var14);
                     if (var15.getValue() == var11 && (var1 == null || var1.generation < var9)) {
                        var1 = new AtomicCheckpoint(var9, var14);
                     }
                  }
               }
            } catch (IOException var18) {
            }
         }
      }

      if (var2 && var1 == null) {
         throw new IOException("No valid world checkpoint: " + var0);
      } else {
         return var1;
      }
   }

   public void write(Path var1) throws IOException {
      AtomicCheckpoint var2 = read(var1);
      byte[] var3 = this.encode();
      replace(Path.of(var1.toString() + ".wal"), var3);

      try {
         if (var2 != null) {
            replace(Path.of(var1.toString() + ".previous"), var2.encode());
         }

         replace(var1, var3);
      } catch (IOException var5) {
         System.err.println("[NPCFW Omni] Checkpoint committed to recovery file: " + var5);
      }
   }

   private byte[] encode() throws IOException {
      if (this.payload.length > 268435456) {
         throw new IOException("World checkpoint exceeds size limit");
      } else {
         CRC32 var1 = new CRC32();
         var1.update(this.payload);
         ByteArrayOutputStream var2 = new ByteArrayOutputStream(this.payload.length + 28);

         try (DataOutputStream var3 = new DataOutputStream(var2)) {
            var3.writeInt(1314345777);
            var3.writeInt(1);
            var3.writeLong(this.generation);
            var3.writeLong(var1.getValue());
            var3.writeInt(this.payload.length);
            var3.write(this.payload);
         }

         return var2.toByteArray();
      }
   }

   private static void replace(Path var0, byte[] var1) throws IOException {
      Path var2 = Path.of(var0.toString() + ".tmp");

      try (FileOutputStream var3 = new FileOutputStream(var2.toFile())) {
         var3.write(var1);
         var3.getChannel().force(true);
      }

      try {
         Files.move(var2, var0, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException var7) {
         Files.move(var2, var0, StandardCopyOption.REPLACE_EXISTING);
      }
   }
}
