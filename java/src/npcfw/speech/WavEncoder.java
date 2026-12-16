package npcfw.speech;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public final class WavEncoder {
   private WavEncoder() {
   }

   public static byte[] encode(byte[] var0, int var1) {
      ByteBuffer var2 = ByteBuffer.allocate(44 + var0.length).order(ByteOrder.LITTLE_ENDIAN);
      var2.put("RIFF".getBytes(StandardCharsets.US_ASCII));
      var2.putInt(36 + var0.length);
      var2.put("WAVE".getBytes(StandardCharsets.US_ASCII));
      var2.put("fmt ".getBytes(StandardCharsets.US_ASCII));
      var2.putInt(16);
      var2.putShort((short)1);
      var2.putShort((short)1);
      var2.putInt(var1);
      var2.putInt(var1 * 2);
      var2.putShort((short)2);
      var2.putShort((short)16);
      var2.put("data".getBytes(StandardCharsets.US_ASCII));
      var2.putInt(var0.length);
      var2.put(var0);
      return var2.array();
   }
}
