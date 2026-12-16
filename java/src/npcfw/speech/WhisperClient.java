package npcfw.speech;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.json.JSONException;
import org.json.JSONObject;

public final class WhisperClient {
   private static final int CONNECT_TIMEOUT_MS = 2000;
   private static final int MAX_RESPONSE_BYTES = 262144;

   private WhisperClient() {
   }

   public static String transcribe(int var0, byte[] var1, String var2, int var3) throws IOException {
      String var4 = "npcfw" + UUID.randomUUID().toString().replace("-", "");
      ByteArrayOutputStream var5 = new ByteArrayOutputStream(var1.length + 1024);
      field(var5, var4, "temperature", "0.0");
      field(var5, var4, "response_format", "json");
      if (var2 != null && !var2.isEmpty()) {
         field(var5, var4, "prompt", var2);
      }

      write(var5, "--" + var4 + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n");
      var5.write(var1);
      write(var5, "\r\n--" + var4 + "--\r\n");
      byte[] var6 = var5.toByteArray();
      HttpURLConnection var7 = (HttpURLConnection)new URL("http://127.0.0.1:" + var0 + "/inference").openConnection();

      String var9;
      try {
         var7.setRequestMethod("POST");
         var7.setConnectTimeout(2000);
         var7.setReadTimeout(var3);
         var7.setDoOutput(true);
         var7.setFixedLengthStreamingMode(var6.length);
         var7.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + var4);

         try (OutputStream var8 = var7.getOutputStream()) {
            var8.write(var6);
         }

         int var18 = var7.getResponseCode();
         if (var18 != 200) {
            throw new IOException("speech server returned HTTP " + var18);
         }

         var9 = parse(readLimited(var7.getInputStream()));
      } finally {
         var7.disconnect();
      }

      return var9;
   }

   static String parse(String var0) throws IOException {
      try {
         return new JSONObject(var0).optString("text", "");
      } catch (JSONException var2) {
         throw new IOException("speech server returned an unreadable reply", var2);
      }
   }

   private static String readLimited(InputStream var0) throws IOException {
      String var5;
      try (InputStream var1 = var0) {
         ByteArrayOutputStream var2 = new ByteArrayOutputStream();
         byte[] var3 = new byte[4096];

         int var4;
         while ((var4 = var1.read(var3)) > 0) {
            var2.write(var3, 0, var4);
            if (var2.size() > 262144) {
               throw new IOException("speech server reply is too large");
            }
         }

         var5 = new String(var2.toByteArray(), StandardCharsets.UTF_8);
      }

      return var5;
   }

   private static void field(ByteArrayOutputStream var0, String var1, String var2, String var3) throws IOException {
      write(var0, "--" + var1 + "\r\nContent-Disposition: form-data; name=\"" + var2 + "\"\r\n\r\n" + var3 + "\r\n");
   }

   private static void write(ByteArrayOutputStream var0, String var1) throws IOException {
      var0.write(var1.getBytes(StandardCharsets.UTF_8));
   }
}
