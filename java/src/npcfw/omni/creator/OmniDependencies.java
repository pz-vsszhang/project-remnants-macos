package npcfw.omni.creator;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import org.json.JSONArray;
import org.json.JSONObject;
import zombie.ZomboidFileSystem;
import zombie.core.skinnedmodel.population.BeardStyle;
import zombie.core.skinnedmodel.population.BeardStyles;
import zombie.core.skinnedmodel.population.ClothingItem;
import zombie.core.skinnedmodel.population.HairStyle;
import zombie.core.skinnedmodel.population.HairStyles;
import zombie.core.skinnedmodel.visual.HumanVisual;
import zombie.core.skinnedmodel.visual.ItemVisual;
import zombie.core.textures.Texture;
import zombie.entity.GameEntity;
import zombie.fileSystem.FileSystem.SubTexture;
import zombie.gameStates.ChooseGameInfo;
import zombie.gameStates.ChooseGameInfo.Mod;
import zombie.gameStates.ChooseGameInfo.TileDef;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoDirections;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.sprite.IsoSprite;
import zombie.iso.sprite.IsoSpriteInstance;
import zombie.scripting.ScriptManager;
import zombie.scripting.entity.GameEntityScript;
import zombie.scripting.objects.Item;
import zombie.scripting.objects.ModelScript;
import zombie.vehicles.BaseVehicle;

public final class OmniDependencies implements AutoCloseable {
   private static OmniDependencies catalog;
   private static final ThreadLocal<OmniDependencies> CURRENT = new ThreadLocal<>();
   private OmniDependencies previous;
   private final LinkedHashMap<String, Mod> mods = new LinkedHashMap<>();
   private final Map<String, String> hair = new HashMap<>();
   private final Map<String, String> beards = new HashMap<>();
   private final Map<String, Set<String>> tiles = new HashMap<>();
   private final Set<String> visited = new HashSet<>();
   private final JSONObject reasons = new JSONObject();

   public static void reset() {
      catalog = null;
   }

   public OmniDependencies() {
      if (catalog != null) {
         this.mods.putAll(catalog.mods);
         this.hair.putAll(catalog.hair);
         this.beards.putAll(catalog.beards);
         this.tiles.putAll(catalog.tiles);
         this.add("ProjectRemnants", "Faction addon runtime");
      } else {
         for (String var2 : ZomboidFileSystem.instance.getModIDs()) {
            Mod var3 = ChooseGameInfo.getAvailableModDetails(var2);
            if (var3 != null) {
               this.mods.put(normalize(var2), var3);

               for (String var7 : new String[]{var3.getVersionDir(), var3.getCommonDir()}) {
                  if (var7 != null) {
                     Path var8 = Paths.get(var7, "media/hairStyles/hairStyles.xml");
                     if (Files.isRegularFile(var8)) {
                        HairStyles var9 = HairStyles.Parse(var8.toString());
                        if (var9 == null) {
                           throw new IllegalStateException("Cannot read hair provider: " + var8);
                        }

                        for (HairStyle var11 : var9.maleStyles) {
                           this.hair.put("M/" + var11.name, normalize(var2));
                        }

                        for (HairStyle var27 : var9.femaleStyles) {
                           this.hair.put("F/" + var27.name, normalize(var2));
                        }
                     }

                     var8 = Paths.get(var7, "media/hairStyles/beardStyles.xml");
                     if (Files.isRegularFile(var8)) {
                        BeardStyles var22 = BeardStyles.Parse(var8.toString());
                        if (var22 == null) {
                           throw new IllegalStateException("Cannot read beard provider: " + var8);
                        }

                        for (BeardStyle var28 : var22.styles) {
                           this.beards.put(var28.name, normalize(var2));
                        }
                     }
                  }
               }
            }
         }

         HashSet var13 = new HashSet();

         for (Entry var15 : this.mods.entrySet()) {
            for (TileDef var17 : ((Mod)var15.getValue()).getTileDefs()) {
               Path var18 = Paths.get(ZomboidFileSystem.instance.getString("media/" + var17.name + ".tiles"));
               if (Files.isRegularFile(var18) && var13.add(var17.fileNumber)) {
                  boolean var19 = var18.toString().endsWith(".patch.tiles");

                  try {
                     String var21 = this.provider(var18);
                     if (var21 == null) {
                        var21 = (String)var15.getKey();
                     }

                     for (String var26 : tileNames(var18, var19)) {
                        if (!var19) {
                           this.tiles.put(var26, new LinkedHashSet<>());
                        }

                        this.tiles.computeIfAbsent(var26, var0 -> new LinkedHashSet<>()).add(var21);
                     }
                  } catch (IOException var12) {
                     throw new IllegalStateException("Cannot read tile provider: " + var18, var12);
                  }
               }
            }
         }

         catalog = this;
         this.add("ProjectRemnants", "Faction addon runtime");
      }
   }

   public OmniDependencies activate() {
      this.previous = CURRENT.get();
      CURRENT.set(this);
      return this;
   }

   static String normalize(String var0) {
      return var0 == null ? "" : var0.replace('\\', ' ').trim();
   }

   private void add(String var1, String var2) {
      var1 = normalize(var1);
      if (!var1.isEmpty() && !var1.equals("pz-vanilla") && !var1.equals("Base")) {
         if (!var1.startsWith("RemnantsFaction_")) {
            JSONArray var3 = this.reasons.optJSONArray(var1);
            if (var3 == null) {
               this.reasons.put(var1, new JSONArray().put(var2));
               Mod var4 = this.mods.get(var1);
               if (var4 != null && var4.getRequire() != null) {
                  for (String var6 : var4.getRequire()) {
                     this.add(var6, "Required by " + var1);
                  }
               }
            }
         }
      }
   }

   public JSONArray required() {
      return OmniProject.dependencies(new JSONArray(this.reasons.keySet()));
   }

   public JSONObject reasons() {
      return new JSONObject(this.reasons.toString());
   }

   @Override
   public void close() {
      if (this.previous == null) {
         CURRENT.remove();
      } else {
         CURRENT.set(this.previous);
      }
   }

   static Set<String> tileNames(Path var0, boolean var1) throws IOException {
      LinkedHashSet var2 = new LinkedHashSet();
      StringBuilder var3 = new StringBuilder();

      try (BufferedInputStream var4 = new BufferedInputStream(Files.newInputStream(var0))) {
         if (!Arrays.equals(var4.readNBytes(4), new byte[]{116, 100, 101, 102}) || IsoWorld.readInt(var4) != 1) {
            throw new IOException("Unsupported tile definition");
         }

         int var5 = IsoWorld.readInt(var4);
         if (var5 < 0 || var5 > 1024) {
            throw new IOException("Invalid tileset count");
         }

         for (int var6 = 0; var6 < var5; var6++) {
            String var7 = IsoWorld.readString(var4, var3).trim();
            IsoWorld.readString(var4, var3);

            for (int var8 = 0; var8 < 3; var8++) {
               IsoWorld.readInt(var4);
            }

            int var14 = IsoWorld.readInt(var4);
            if (var14 < 0 || var14 > 1024) {
               throw new IOException("Invalid tile count");
            }

            for (int var9 = 0; var9 < var14; var9++) {
               int var10 = IsoWorld.readInt(var4);
               if (var10 < 0 || var10 > 65536) {
                  throw new IOException("Invalid property count");
               }

               if (!var1 || var10 > 0) {
                  var2.add(var7 + "_" + var9);
               }

               for (int var11 = 0; var11 < var10; var11++) {
                  IsoWorld.readString(var4, var3);
                  IsoWorld.readString(var4, var3);
               }
            }
         }
      }

      return var2;
   }

   private String provider(Path var1) {
      var1 = var1.toAbsolutePath().normalize();

      for (Entry var3 : this.mods.entrySet()) {
         String var4 = ((Mod)var3.getValue()).getDir();
         if (var4 != null && var1.startsWith(Paths.get(var4).toAbsolutePath().normalize())) {
            return (String)var3.getKey();
         }
      }

      return null;
   }

   private void file(String var1, String var2) {
      if (var1 != null && !var1.isEmpty()) {
         String var3 = ZomboidFileSystem.instance.getString(var1);
         Path var4 = Paths.get(var3 == null ? var1 : var3).toAbsolutePath().normalize();
         this.add(this.provider(var4), var2);
      }
   }

   private void model(String var1, String var2) {
      if (var1 != null && !var1.isEmpty()) {
         ModelScript var3 = ScriptManager.instance.getModelScript(var1);
         if (var3 != null) {
            this.file(var3.getFileName(), var2);
            var1 = var3.getMeshName();
            this.texture(var3.getTextureName(), var2);
         }

         if (var1 != null && !var1.isEmpty()) {
            int var4 = var1.indexOf(124);
            if (var4 >= 0) {
               var1 = var1.substring(0, var4);
            }

            if (var1.startsWith("x:")) {
               var1 = var1.substring(2);
            }

            for (String var8 : new String[]{".fbx", ".x", ".txt"}) {
               this.file("media/models_X/" + var1 + var8, var2);
            }
         }
      }
   }

   private void texture(String var1, String var2) {
      if (var1 != null && !var1.isEmpty()) {
         this.file("media/textures/" + var1 + (var1.endsWith(".png") ? "" : ".png"), var2);
      }
   }

   private void script(GameEntityScript var1) {
      if (var1 != null) {
         this.add(var1.getModID(), var1.getFullName());
         this.file(var1.getFileAbsPath(), var1.getFullName());
      }
   }

   private void item(InventoryItem var1) {
      String var2 = var1.getFullType();
      boolean var3 = var1 instanceof HandWeapon && ((HandWeapon)var1).isRoundChambered();
      if ((var1.getCurrentAmmoCount() > 0 || var3) && var1.getAmmoType() != null) {
         this.script(ScriptManager.instance.FindItem(var1.getAmmoType().getItemKey()));
      }

      if (var1 instanceof HandWeapon && ((HandWeapon)var1).isContainsClip()) {
         this.script(ScriptManager.instance.FindItem(((HandWeapon)var1).getMagazineType()));
      }

      if (this.visited.add("item/" + var2)) {
         Item var4 = var1.getScriptItem();
         this.script(var4);
         if (var4 != null) {
            this.model(var4.getStaticModel(), var2);
            this.model(var4.getWorldStaticModel(), var2);
            ClothingItem var5 = var4.getClothingItemAsset();
            if (var5 != null) {
               this.file(var5.getPath().getPath(), var2);
               this.model(var5.getMaleModel(), var2);
               this.model(var5.getFemaleModel(), var2);

               for (String var7 : var5.baseTextures) {
                  this.texture(var7, var2);
               }

               for (String var9 : var5.textureChoices) {
                  this.texture(var9, var2);
               }
            }
         }
      }
   }

   private void sprite(IsoSprite var1) {
      if (var1 != null && this.visited.add("tile/" + var1.id + "/" + var1.name)) {
         for (String var3 : this.tiles.getOrDefault(var1.name, Collections.emptySet())) {
            this.add(var3, "Tile: " + var1.name);
         }

         Texture var6 = var1.getTextureForCurrentFrame(IsoDirections.N);
         if (var6 == null) {
            var6 = var1.texture;
         }

         if (var6 != null) {
            try {
               Field var7 = Texture.class.getDeclaredField("subTexture");
               var7.setAccessible(true);
               SubTexture var4 = (SubTexture)var7.get(var6);
               if (var4 != null) {
                  this.file("media/texturepacks/" + var4.packName + ".pack", "Tile: " + var1.name);
               }

               this.texture(var6.getName(), "Tile: " + var1.name);
            } catch (ReflectiveOperationException var5) {
               throw new IllegalStateException("Cannot identify tile texture provider", var5);
            }
         }
      }
   }

   private void human(HumanVisual var1) {
      String var2 = var1.getHairModel();
      String var3 = var1.getBeardModel();
      String var4 = var1.isFemale() ? "F/" : "M/";
      this.add(this.hair.get(var4 + var2), "Hair: " + var2);
      this.add(this.hair.get(var4 + var1.getNonAttachedHair()), "Hair: " + var1.getNonAttachedHair());
      this.add(this.beards.get(var3), "Beard: " + var3);
      HairStyle var5 = HairStyles.instance == null
         ? null
         : (var1.isFemale() ? HairStyles.instance.FindFemaleStyle(var2) : HairStyles.instance.FindMaleStyle(var2));
      if (var5 != null) {
         this.model(var5.model, "Hair: " + var2);
         this.texture(var5.texture, "Hair: " + var2);
      }

      BeardStyle var6 = BeardStyles.instance == null ? null : BeardStyles.instance.FindStyle(var3);
      if (var6 != null) {
         this.model(var6.model, "Beard: " + var3);
         this.texture(var6.texture, "Beard: " + var3);
      }

      this.texture(var1.getSkinTexture(), "Character skin");
   }

   public static void record(Object var0) {
      OmniDependencies var1 = CURRENT.get();
      if (var1 != null) {
         if (var0 instanceof InventoryItem) {
            var1.item((InventoryItem)var0);
         }

         if (var0 instanceof GameEntity) {
            var1.script(((GameEntity)var0).getEntityScript());
         }

         if (var0 instanceof IsoObject) {
            IsoObject var2 = (IsoObject)var0;
            var1.sprite(var2.getSprite());
            var1.sprite(var2.getOverlaySprite());
            if (var2.getAttachedAnimSprite() != null) {
               for (IsoSpriteInstance var4 : var2.getAttachedAnimSprite()) {
                  var1.sprite(var4.parentSprite);
               }
            }
         }

         if (var0 instanceof HumanVisual) {
            var1.human((HumanVisual)var0);
         }

         if (var0 instanceof ItemVisual) {
            var1.script(((ItemVisual)var0).getScriptItem());
         }

         if (var0 instanceof BaseVehicle) {
            BaseVehicle var5 = (BaseVehicle)var0;
            if (var5.getScript() != null) {
               var1.file(var5.getScript().getFileName(), "Vehicle: " + var5.getScriptName());
            }
         }
      }
   }
}
