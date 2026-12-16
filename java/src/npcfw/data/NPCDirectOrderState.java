package npcfw.data;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import npcfw.conversation.LLMActionProposal;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class NPCDirectOrderState {
   public String id = UUID.randomUUID().toString();
   public LLMActionProposal proposal;
   public NPCDirectOrderState.Stage stage = NPCDirectOrderState.Stage.START;
   public String issuerId = "";
   public String actorId = "";
   public String recipientId = "";
   public String conversationNpcId = "";
   public String summary = "";
   public String status = "ACCEPTED";
   public String detail = "";
   public String result = "CANCELLED";
   public String targetId = "";
   public String resolvedMode = "";
   public String failureReason = "";
   public NPCDirectOrderState.Ref destination;
   public NPCDirectOrderState.Ref location;
   public final List<NPCDirectOrderState.Cargo> cargo = new ArrayList<>();
   public long createdAt = System.currentTimeMillis();
   public long updatedAt = this.createdAt;
   public float elapsed;
   public int completedCount;
   public boolean adapterStarted;
   public NPCDirectOrderState replacement;

   public void save(DataOutputStream var1) throws IOException {
      this.save(var1, true);
   }

   private void save(DataOutputStream var1, boolean var2) throws IOException {
      var1.writeInt(5);
      var1.writeUTF(this.id);
      var1.writeUTF(this.proposal.toJson().toString());
      var1.writeUTF(this.stage.name());
      var1.writeUTF(this.issuerId);
      var1.writeUTF(this.actorId);
      var1.writeUTF(this.recipientId);
      var1.writeUTF(this.conversationNpcId);
      var1.writeUTF(this.summary);
      var1.writeUTF(this.status);
      var1.writeUTF(this.detail);
      var1.writeUTF(this.result);
      var1.writeUTF(this.targetId);
      var1.writeUTF(this.resolvedMode);
      var1.writeUTF(this.failureReason);
      writeRef(var1, this.destination);
      writeRef(var1, this.location);
      var1.writeLong(this.createdAt);
      var1.writeLong(this.updatedAt);
      var1.writeFloat(this.elapsed);
      var1.writeBoolean(this.adapterStarted);
      var1.writeInt(this.completedCount);
      var1.writeInt(this.cargo.size());

      for (NPCDirectOrderState.Cargo var4 : this.cargo) {
         var1.writeInt(var4.id);
         var1.writeUTF(var4.fullType);
         writeRef(var1, var4.source);
         var1.writeInt(var4.amount);
         var1.writeUTF(var4.recipientId);
         writeRef(var1, var4.destination);
         var1.writeBoolean(var4.supply);
         var1.writeUTF(var4.purpose);
         var1.writeBoolean(var4.acquired);
         var1.writeBoolean(var4.delivered);
      }

      var1.writeBoolean(var2 && this.replacement != null);
      if (var2 && this.replacement != null) {
         this.replacement.save(var1, false);
      }
   }

   public static NPCDirectOrderState load(DataInputStream var0) throws IOException {
      return load(var0, true);
   }

   private static NPCDirectOrderState load(DataInputStream var0, boolean var1) throws IOException {
      int var2 = var0.readInt();
      if (var2 >= 1 && var2 <= 5) {
         NPCDirectOrderState var3 = new NPCDirectOrderState();

         try {
            var3.id = text(var0, 80);
            JSONObject var4 = new JSONObject(text(var0, 3200));
            if (!var4.has("deliveries")) {
               var4.put("deliveries", new JSONArray());
            }

            if (var4.optString("type").equals("STATUS") && var4.optString("mode").isEmpty()) {
               var4.put("mode", "order");
            }

            var3.proposal = LLMActionProposal.fromJson(var4);
            var3.stage = NPCDirectOrderState.Stage.valueOf(text(var0, 24));
            var3.issuerId = text(var0, 200);
            var3.actorId = text(var0, 200);
            var3.recipientId = text(var0, 200);
            var3.conversationNpcId = text(var0, 200);
            var3.summary = text(var0, 720);
            var3.status = text(var0, 40);
            var3.detail = text(var0, 1000);
            var3.result = text(var0, 40);
            var3.targetId = text(var0, 200);
            var3.resolvedMode = text(var0, 1024);
            var3.failureReason = text(var0, 1000);
            var3.destination = readRef(var0);
            var3.location = readRef(var0);
            var3.createdAt = var0.readLong();
            var3.updatedAt = var0.readLong();
            var3.elapsed = var0.readFloat();
            var3.adapterStarted = var0.readBoolean();
            if (var2 >= 5) {
               var3.completedCount = var0.readInt();
            }

            if (var3.completedCount < 0 || var3.completedCount > 10000000) {
               throw new IOException("Invalid completed item count");
            } else if (Float.isFinite(var3.elapsed) && !(var3.elapsed < 0.0F)) {
               int var5 = var0.readInt();
               if (var5 >= 0 && var5 <= 1024) {
                  for (int var6 = 0; var6 < var5; var6++) {
                     NPCDirectOrderState.Cargo var7 = new NPCDirectOrderState.Cargo();
                     var7.id = var0.readInt();
                     var7.fullType = text(var0, 160);
                     var7.source = readRef(var0);
                     if (var2 >= 2) {
                        var7.amount = var0.readInt();
                     }

                     if (var2 >= 3) {
                        var7.recipientId = text(var0, 200);
                     }

                     if (var2 >= 4) {
                        var7.destination = readRef(var0);
                        var7.supply = var0.readBoolean();
                     }

                     if (var2 >= 5) {
                        var7.purpose = text(var0, 32);
                     }

                     if (var7.amount < 0 || var7.amount > 10000) {
                        throw new IOException("Invalid direct order cargo amount");
                     }

                     var7.acquired = var0.readBoolean();
                     var7.delivered = var0.readBoolean();
                     var3.cargo.add(var7);
                  }

                  if (var0.readBoolean()) {
                     if (!var1) {
                        throw new IOException("Nested replacement orders");
                     }

                     var3.replacement = load(var0, false);
                  }

                  if (var2 < 4 && var3.proposal.type == LLMActionProposal.Type.RESUPPLY && var3.stage != NPCDirectOrderState.Stage.RECOVER) {
                     var3.stage = NPCDirectOrderState.Stage.START;
                     var3.adapterStarted = false;
                     var3.resolvedMode = "resume_resupply";
                  }

                  return var3;
               } else {
                  throw new IOException("Invalid direct order cargo count");
               }
            } else {
               throw new IOException("Invalid order elapsed time");
            }
         } catch (JSONException | IllegalArgumentException var8) {
            throw new IOException("Invalid saved direct order", var8);
         }
      } else {
         throw new IOException("Unknown direct order version");
      }
   }

   public boolean hasUndeliveredCargo() {
      for (NPCDirectOrderState.Cargo var2 : this.cargo) {
         if (var2.acquired && !var2.delivered) {
            return true;
         }
      }

      return false;
   }

   private static void writeRef(DataOutputStream var0, NPCDirectOrderState.Ref var1) throws IOException {
      var0.writeBoolean(var1 != null);
      if (var1 != null) {
         var0.writeInt(var1.x);
         var0.writeInt(var1.y);
         var0.writeInt(var1.z);
         var0.writeInt(var1.objectIndex);
         var0.writeInt(var1.containerIndex);
         var0.writeUTF(var1.key);
         var0.writeUTF(var1.label);
         var0.writeUTF(var1.containerType);
         var0.writeUTF(var1.spriteName);
      }
   }

   private static NPCDirectOrderState.Ref readRef(DataInputStream var0) throws IOException {
      if (!var0.readBoolean()) {
         return null;
      } else {
         NPCDirectOrderState.Ref var1 = new NPCDirectOrderState.Ref();
         var1.x = var0.readInt();
         var1.y = var0.readInt();
         var1.z = var0.readInt();
         var1.objectIndex = var0.readInt();
         var1.containerIndex = var0.readInt();
         var1.key = text(var0, 200);
         var1.label = text(var0, 160);
         var1.containerType = text(var0, 160);
         var1.spriteName = text(var0, 200);
         if (Math.abs((long)var1.x) <= 1000000L
            && Math.abs((long)var1.y) <= 1000000L
            && var1.z >= -32
            && var1.z <= 64
            && var1.objectIndex >= -1
            && var1.containerIndex >= -1) {
            return var1;
         } else {
            throw new IOException("Invalid direct order tile");
         }
      }
   }

   private static String text(DataInputStream var0, int var1) throws IOException {
      String var2 = var0.readUTF();
      if (var2.length() > var1) {
         throw new IOException("Oversized direct order field");
      } else {
         return var2;
      }
   }

   public static final class Cargo {
      public int id;
      public int amount;
      public String fullType = "";
      public String purpose = "";
      public String recipientId = "";
      public NPCDirectOrderState.Ref source;
      public NPCDirectOrderState.Ref destination;
      public boolean supply;
      public boolean acquired;
      public boolean delivered;
   }

   public static final class Event {
      public final String orderId;
      public final String issuerId;
      public final String actorName;
      public final String status;
      public final String summary;
      public final long at;

      public Event(String var1, String var2, String var3, String var4, String var5, long var6) {
         this.orderId = var1;
         this.issuerId = var2;
         this.actorName = var3;
         this.status = var4;
         this.summary = var5;
         this.at = var6;
      }

      public void save(DataOutputStream var1) throws IOException {
         var1.writeUTF(this.orderId);
         var1.writeUTF(this.issuerId);
         var1.writeUTF(this.actorName);
         var1.writeUTF(this.status);
         var1.writeUTF(this.summary);
         var1.writeLong(this.at);
      }

      public static NPCDirectOrderState.Event load(DataInputStream var0) throws IOException {
         return new NPCDirectOrderState.Event(
            NPCDirectOrderState.text(var0, 80),
            NPCDirectOrderState.text(var0, 200),
            NPCDirectOrderState.text(var0, 160),
            NPCDirectOrderState.text(var0, 40),
            NPCDirectOrderState.text(var0, 1000),
            var0.readLong()
         );
      }
   }

   public static final class Ref {
      public int x;
      public int y;
      public int z;
      public int objectIndex = -1;
      public int containerIndex = -1;
      public String key = "";
      public String label = "";
      public String containerType = "";
      public String spriteName = "";

      public Ref() {
      }

      public Ref(int var1, int var2, int var3, String var4) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.label = var4;
      }
   }

   public static enum Stage {
      START,
      ACQUIRE,
      DELIVER,
      TRAVEL,
      RETURN,
      HOLD,
      ADAPTER,
      RECOVER;
   }
}
