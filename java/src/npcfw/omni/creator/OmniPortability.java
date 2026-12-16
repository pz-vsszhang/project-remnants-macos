package npcfw.omni.creator;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Map.Entry;
import org.json.JSONObject;
import zombie.iso.IsoWallBloodSplat;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.iso.sprite.IsoSprite;
import zombie.iso.sprite.IsoSpriteManager;
import zombie.radio.ZomboidRadio;
import zombie.radio.media.MediaData;
import zombie.world.DictionaryData;
import zombie.world.WorldDictionary;

public final class OmniPortability implements AutoCloseable {
   private static final ThreadLocal<OmniPortability> CURRENT = new ThreadLocal<>();
   private final JSONObject dictionary;
   private final double hoursDelta;
   private final OmniPortability previous;

   public OmniPortability(JSONObject var1, double var2) {
      this.dictionary = var1;
      this.hoursDelta = var2;
      this.previous = CURRENT.get();
      CURRENT.set(this);
   }

   @Override
   public void close() {
      if (this.previous == null) {
         CURRENT.remove();
      } else {
         CURRENT.set(this.previous);
      }
   }

   public static short item(short var0) {
      OmniPortability var1 = CURRENT.get();
      if (var1 == null) {
         return var0;
      } else {
         String var2 = var1.dictionary.getJSONObject("items").getString(Short.toString(var0));
         short var3 = WorldDictionary.getItemRegistryID(var2);
         if (var3 == -1) {
            throw new IllegalStateException("Missing item: " + var2);
         } else {
            return var3;
         }
      }
   }

   public static short entity(short var0) {
      OmniPortability var1 = CURRENT.get();
      if (var1 == null) {
         return var0;
      } else {
         String var2 = var1.dictionary.getJSONObject("entities").getString(Short.toString(var0));
         short var3 = WorldDictionary.getEntityRegistryID(var2);
         if (var3 == -1) {
            throw new IllegalStateException("Missing entity: " + var2);
         } else {
            return var3;
         }
      }
   }

   public static byte object(byte var0) {
      OmniPortability var1 = CURRENT.get();
      return var1 == null ? var0 : WorldDictionary.getIdForObjectName(var1.dictionary.getJSONObject("objects").getString(Byte.toString(var0)));
   }

   public static IsoSprite sprite(IsoSpriteManager var0, int var1) {
      OmniPortability var2 = CURRENT.get();
      if (var2 != null && var1 != -1) {
         String var3 = var2.dictionary.getJSONObject("sprites").getString(Integer.toString(var1));
         IsoSprite var4 = var0.namedMap.get(var3);
         if (var4 == null) {
            throw new IllegalStateException("Missing tile: " + var3);
         } else {
            return var4;
         }
      } else {
         return IsoSprite.getSprite(var0, var1);
      }
   }

   public static String spriteName(int var0) {
      OmniPortability var1 = CURRENT.get();
      return var1 == null ? WorldDictionary.getSpriteNameFromID(var0) : var1.dictionary.getJSONObject("spriteNames").getString(Integer.toString(var0));
   }

   public static void worldItem(IsoWorldInventoryObject var0) {
      OmniPortability var1 = CURRENT.get();
      if (var1 != null && var0.dropTime >= 0.0) {
         var0.dropTime = var0.dropTime + var1.hoursDelta;
      }
   }

   public static void wallBlood(IsoWallBloodSplat var0) {
      OmniPortability var1 = CURRENT.get();
      if (var1 != null) {
         var0.worldAge = (float)(var0.worldAge + var1.hoursDelta);
      }
   }

   public static short media(short var0) {
      OmniPortability var1 = CURRENT.get();
      if (var1 != null && var0 >= 0) {
         String var2 = var1.dictionary.getJSONObject("media").getString(Short.toString(var0));
         MediaData var3 = ZomboidRadio.getInstance().getRecordedMedia().getMediaData(var2);
         if (var3 == null) {
            throw new IllegalStateException("Missing recorded media: " + var2);
         } else {
            return var3.getIndex();
         }
      } else {
         return var0;
      }
   }

   public static JSONObject capture() {
      JSONObject var0 = new JSONObject();
      JSONObject var1 = new JSONObject();
      JSONObject var2 = new JSONObject();
      JSONObject var3 = new JSONObject();
      JSONObject var4 = new JSONObject();

      for (int var5 = -32768; var5 <= 32767; var5++) {
         String var6 = WorldDictionary.getItemTypeFromID((short)var5);
         if (var6 != null) {
            var0.put(Short.toString((short)var5), var6);
         }

         var6 = WorldDictionary.getEntityTypeFromID((short)var5);
         if (var6 != null) {
            var1.put(Short.toString((short)var5), var6);
         }
      }

      try {
         Field var10 = WorldDictionary.class.getDeclaredField("data");
         var10.setAccessible(true);
         Object var15 = var10.get(null);
         var10 = DictionaryData.class.getDeclaredField("objectIdToNameMap");
         var10.setAccessible(true);

         for (Entry var8 : ((Map<?, ?>)var10.get(var15)).entrySet()) {
            var2.put(var8.getKey().toString(), var8.getValue());
         }
      } catch (ReflectiveOperationException var9) {
         throw new IllegalStateException("Cannot read registered world objects", var9);
      }

      for (IsoSprite var16 : IsoSpriteManager.instance.namedMap.values()) {
         if (var16 != null && var16.name != null) {
            var3.put(Integer.toString(var16.id), var16.name);
            int var18 = WorldDictionary.getIdForSpriteName(var16.name);
            if (var18 != -1) {
               var4.put(Integer.toString(var18), var16.name);
            }
         }
      }

      JSONObject var13 = new JSONObject();

      for (int var17 = 0; var17 <= 32767; var17++) {
         MediaData var19 = ZomboidRadio.getInstance().getRecordedMedia().getMediaDataFromIndex((short)var17);
         if (var19 != null) {
            var13.put(Integer.toString(var17), var19.getId());
         }
      }

      return new JSONObject().put("items", var0).put("entities", var1).put("objects", var2).put("sprites", var3).put("spriteNames", var4).put("media", var13);
   }

   public static void validate(JSONObject var0) {
      for (String var4 : new String[]{"items", "entities", "objects", "sprites", "spriteNames", "media"}) {
         var0.getJSONObject(var4);
      }
   }
}
