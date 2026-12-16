package npcfw.conversation;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

public final class ActionReplyCli {
   private ActionReplyCli() {
   }

   public static void main(String[] var0) throws Exception {
      PrintStream var1 = new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8");
      System.setOut(System.err);
      BufferedReader var2 = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
      var1.println(new JSONObject().put("ready", true));

      String var3;
      while ((var3 = var2.readLine()) != null) {
         if (!var3.isBlank()) {
            var1.println(handle(var3));
         }
      }
   }

   static String handle(String var0) {
      try {
         JSONObject var1 = new JSONObject(var0);
         LLMConversationService.ActionReading var2 = LLMConversationService.readActionReply(
            var1.optString("content"), var1.optString("text"), var1.optString("pendingOrderText"), var1.optInt("attempt")
         );
         return new JSONObject()
            .put("action", var2.envelope == null ? JSONObject.NULL : var2.envelope.action.toJson())
            .put("dialogue", var2.envelope == null ? "" : var2.envelope.dialogue)
            .put("rejected", var2.rejected)
            .put("reason", var2.reason)
            .put("error", var2.error)
            .toString();
      } catch (RuntimeException var3) {
         return new JSONObject().put("action", JSONObject.NULL).put("rejected", "").put("reason", "").put("error", "reader failure: " + var3).toString();
      }
   }
}
