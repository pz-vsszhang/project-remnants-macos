package npcfw.omni.creator;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.text.Normalizer.Form;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.json.JSONArray;
import org.json.JSONObject;

public final class OmniProject {
   public static final int VERSION = 1;
   public static final int MAX_BYTES = 536870912;
   public static final int MAX_TILES = 1048576;
   public final JSONObject root;

   public OmniProject() {
      this.root = new JSONObject().put("version", 1).put("npcs", new JSONArray()).put("factions", new JSONArray()).put("presets", new JSONArray());
   }

   public OmniProject(JSONObject var1) {
      this.root = new JSONObject(var1.toString());
      if (this.root.getInt("version") != 1) {
         throw new IllegalArgumentException("Unsupported creator version");
      } else {
         unique(this.root.getJSONArray("npcs"));
         unique(this.root.getJSONArray("factions"));
         if (!this.root.has("presets")) {
            this.root.put("presets", new JSONArray());
         }
      }
   }

   public JSONObject find(String var1, String var2) {
      for (Object var4 : this.root.getJSONArray(var1)) {
         JSONObject var5 = (JSONObject)var4;
         if (var5.getString("id").equals(var2)) {
            return var5;
         }
      }

      throw new IllegalArgumentException("Unknown " + var1 + ": " + var2);
   }

   public void put(String var1, JSONObject var2) {
      id(var2.getString("id"));
      name(var2.getString("name"));
      JSONArray var3 = this.root.getJSONArray(var1);

      for (int var4 = 0; var4 < var3.length(); var4++) {
         if (var3.getJSONObject(var4).getString("id").equals(var2.getString("id"))) {
            var3.put(var4, var2);
            return;
         }
      }

      if (var3.length() >= 10000) {
         throw new IllegalArgumentException("Creator record limit exceeded");
      } else {
         var3.put(var2);
      }
   }

   public void remove(String var1, String var2) {
      JSONArray var3 = this.root.getJSONArray(var1);

      for (int var4 = 0; var4 < var3.length(); var4++) {
         if (var3.getJSONObject(var4).getString("id").equals(var2)) {
            var3.remove(var4);
            return;
         }
      }
   }

   public List<String> validate(String var1) {
      ArrayList var2 = new ArrayList();
      JSONObject var3 = this.find("factions", var1);
      JSONArray var4 = var3.optJSONArray("claims");
      if (var4 == null || var4.isEmpty()) {
         var2.add("CLAIM_REQUIRED");
      }

      long var5 = 0L;
      if (var4 != null) {
         for (Object var8 : var4) {
            JSONArray var9 = (JSONArray)var8;

            try {
               bounds(var9);
               var5 += ((long)var9.getInt(3) - var9.getInt(0) + 1L) * ((long)var9.getInt(4) - var9.getInt(1) + 1L) * (var9.getInt(5) - var9.getInt(2) + 1);
            } catch (RuntimeException var17) {
               var2.add("INVALID_CLAIM");
            }
         }
      }

      if (var5 > 1048576L) {
         var2.add("CLAIM_TOO_LARGE");
         return var2;
      } else {
         for (Object var20 : this.root.getJSONArray("npcs")) {
            JSONObject var22 = (JSONObject)var20;
            if (var1.equals(var22.optString("faction")) && var22.optBoolean("deployed")) {
               JSONArray var10 = var22.optJSONArray("position");
               if (var10 == null || var10.length() != 3 || !contains(var4, var10.getDouble(0), var10.getDouble(1), var10.getDouble(2))) {
                  var2.add("NPC_OUTSIDE_CLAIM: " + var22.getString("name"));
               }

               if (!var22.has("data")) {
                  var2.add("NPC_PROFILE_REQUIRED: " + var22.getString("name"));
               }
            }
         }

         JSONArray var19 = var3.optJSONArray("assignments");
         HashSet var21 = new HashSet();
         if (var19 != null) {
            for (Object var24 : var19) {
               JSONObject var11 = (JSONObject)var24;
               JSONArray var12 = var11.getJSONArray("position");
               if (!contains(var4, var12.getDouble(0), var12.getDouble(1), var12.getDouble(2))) {
                  var2.add("ASSIGNMENT_OUTSIDE_CLAIM: " + var11.optString("kind"));
               }

               if (var11.has("bounds")) {
                  JSONArray var13 = var11.getJSONArray("bounds");
                  bounds(var13);
                  if (((long)var13.getInt(3) - var13.getInt(0) + 1L) * ((long)var13.getInt(4) - var13.getInt(1) + 1L) > 1048576L) {
                     var2.add("WORK_AREA_TOO_LARGE");
                     continue;
                  }

                  for (int var14 = var13.getInt(1); var14 <= var13.getInt(4); var14++) {
                     for (int var15 = var13.getInt(0); var15 <= var13.getInt(3); var15++) {
                        if (!contains(var4, var15, var14, var13.getInt(2))) {
                           var2.add("WORK_AREA_OUTSIDE_CLAIM");
                           var14 = var13.getInt(4);
                           break;
                        }
                     }
                  }
               }

               String var25 = var11.optString("npc");
               if (!var25.isEmpty()) {
                  try {
                     if (!var1.equals(this.find("npcs", var25).optString("faction"))) {
                        var2.add("ASSIGNMENT_WRONG_FACTION: " + var25);
                     }
                  } catch (RuntimeException var16) {
                     var2.add("ASSIGNMENT_MISSING_NPC: " + var25);
                  }
               }

               if ("BED".equals(var11.optString("kind")) && !var21.add(var12.toString() + ":" + var11.optInt("slot"))) {
                  var2.add("BED_ALREADY_ASSIGNED");
               }
            }
         }

         return var2;
      }
   }

   public OmniProject factionProject(String var1) {
      OmniProject var2 = new OmniProject();
      var2.put("factions", new JSONObject(this.find("factions", var1).toString()));

      for (Object var4 : this.root.getJSONArray("npcs")) {
         JSONObject var5 = (JSONObject)var4;
         if (var1.equals(var5.optString("faction")) && var5.optBoolean("deployed")) {
            var2.put("npcs", new JSONObject(var5.toString()));
         }
      }

      return var2;
   }

   public static void bounds(JSONArray var0) {
      if (var0.length() != 6) {
         throw new IllegalArgumentException("Expected six bounds");
      } else {
         for (int var1 = 0; var1 < 6; var1++) {
            double var2 = var0.getDouble(var1);
            if (!Double.isFinite(var2) || var2 != Math.rint(var2) || Math.abs(var2) > 1000000.0) {
               throw new IllegalArgumentException("Invalid coordinate");
            }
         }

         if (var0.getInt(0) > var0.getInt(3)
            || var0.getInt(1) > var0.getInt(4)
            || var0.getInt(2) > var0.getInt(5)
            || var0.getInt(2) < -32
            || var0.getInt(5) > 31) {
            throw new IllegalArgumentException("Invalid bounds");
         }
      }
   }

   public static boolean contains(JSONArray var0, double var1, double var3, double var5) {
      if (var0 != null && Double.isFinite(var1) && Double.isFinite(var3) && Double.isFinite(var5)) {
         var1 = Math.floor(var1);
         var3 = Math.floor(var3);
         var5 = Math.floor(var5);

         for (Object var8 : var0) {
            JSONArray var9 = (JSONArray)var8;
            if (var1 >= var9.getInt(0)
               && var3 >= var9.getInt(1)
               && var5 >= var9.getInt(2)
               && var1 <= var9.getInt(3)
               && var3 <= var9.getInt(4)
               && var5 <= var9.getInt(5)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static boolean overlaps(JSONArray var0, JSONArray var1) {
      for (Object var3 : var0) {
         for (Object var5 : var1) {
            JSONArray var6 = (JSONArray)var3;
            JSONArray var7 = (JSONArray)var5;
            if (var6.getInt(0) <= var7.getInt(3)
               && var6.getInt(3) >= var7.getInt(0)
               && var6.getInt(1) <= var7.getInt(4)
               && var6.getInt(4) >= var7.getInt(1)
               && var6.getInt(2) <= var7.getInt(5)
               && var6.getInt(5) >= var7.getInt(2)) {
               return true;
            }
         }
      }

      return false;
   }

   public static String id(String var0) {
      if (var0 != null && var0.matches("[\\p{L}\\p{N}][\\p{L}\\p{N}_.-]{0,79}")) {
         return var0;
      } else {
         throw new IllegalArgumentException("Invalid identity");
      }
   }

   public static String name(String var0) {
      if (var0 != null && !var0.trim().isEmpty() && var0.length() <= 160 && !var0.chars().anyMatch(Character::isISOControl)) {
         return var0.trim();
      } else {
         throw new IllegalArgumentException("Invalid name");
      }
   }

   public static String addonName(String var0) {
      String var1 = Normalizer.normalize(name(var0), Form.NFKC).replaceAll("[^\\p{L}\\p{N}]+", "_").replaceAll("^_+|_+$", "");
      if (var1.isEmpty()) {
         var1 = "Faction";
      }

      if (var1.length() > 72) {
         var1 = var1.substring(0, 72).replaceAll("_+$", "");
      }

      if (var1.matches("(?i)(CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]|ProjectRemnants)")) {
         var1 = "Faction_" + var1;
      }

      return id(var1);
   }

   static void copyExport(Path var0, Path var1) throws IOException {
      try (Stream<Path> var2 = Files.walk(var0)) {
         for (Path var4 : (Iterable<Path>)var2.sorted()::iterator) {
            if (Files.isSymbolicLink(var4)) {
               throw new IOException("EXPORT_LINK_NOT_ALLOWED: " + var4);
            }

            Path var5 = var1.resolve(var0.relativize(var4));
            if (Files.isSymbolicLink(var5)) {
               throw new IOException("EXPORT_LINK_NOT_ALLOWED: " + var5);
            }

            if (Files.isDirectory(var4)) {
               Files.createDirectories(var5);
            } else {
               atomicWrite(var5, Files.readAllBytes(var4));
            }
         }
      }
   }

   private static String modId(String var0) {
      String var1 = var0.trim();

      while (var1.startsWith("\\")) {
         var1 = var1.substring(1);
      }

      if (!var1.isEmpty() && !var1.contains(",") && !var1.contains("\\") && !var1.chars().anyMatch(Character::isISOControl)) {
         return var1;
      } else {
         throw new IllegalArgumentException("Invalid dependency mod ID");
      }
   }

   public static JSONArray dependencies(JSONArray... var0) {
      LinkedHashSet var1 = new LinkedHashSet();
      var1.add("ProjectRemnants");

      for (JSONArray var5 : var0) {
         if (var5 != null) {
            for (Object var7 : var5) {
               String var8 = modId((String)var7);
               if (!var8.startsWith("RemnantsFaction_")) {
                  var1.add(var8);
               }
            }
         }
      }

      return new JSONArray(var1);
   }

   public static void retainDependencies(JSONObject var0, JSONArray... var1) {
      JSONArray var2 = dependencies(var0.optJSONArray("dependencies"));

      for (JSONArray var6 : var1) {
         var2 = dependencies(var2, var6);
      }

      var0.put("dependencies", var2);
   }

   public static void requireDependencies(JSONArray var0, JSONArray var1) throws IOException {
      HashSet var2 = new HashSet();

      for (Object var4 : var1) {
         var2.add(modId((String)var4));
      }

      ArrayList var6 = new ArrayList();

      for (Object var5 : dependencies(var0)) {
         if (!var2.contains((String)var5)) {
            var6.add((String)var5);
         }
      }

      if (!var6.isEmpty()) {
         throw new IOException("MISSING_DEPENDENCY: " + String.join(", ", var6));
      }
   }

   public static String modInfo(String var0, String var1, JSONArray var2) {
      ArrayList var3 = new ArrayList();

      for (Object var5 : dependencies(var2)) {
         var3.add((String)var5);
      }

      return "name="
         + name(var0)
         + "\nid="
         + id(var1)
         + "\nrequire="
         + String.join(",", var3)
         + "\ndescription=Faction settlement for Project Remnants. New worlds only.\n";
   }

   private static void unique(JSONArray var0) {
      HashSet var1 = new HashSet();
      if (var0.length() > 10000) {
         throw new IllegalArgumentException("Too many records");
      } else {
         for (Object var3 : var0) {
            if (!var1.add(id(((JSONObject)var3).getString("id")))) {
               throw new IllegalArgumentException("Duplicate identity");
            }
         }
      }
   }

   public static void atomicWrite(Path var0, byte[] var1) throws IOException {
      Files.createDirectories(var0.toAbsolutePath().getParent());
      Path var2 = var0.resolveSibling(var0.getFileName() + ".tmp");

      try (FileOutputStream var3 = new FileOutputStream(var2.toFile())) {
         var3.write(var1);
         var3.getFD().sync();
      }

      try {
         Files.move(var2, var0, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException var7) {
         Files.move(var2, var0, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   public static String digest(byte[] var0) {
      try {
         byte[] var1 = MessageDigest.getInstance("SHA-256").digest(var0);
         StringBuilder var2 = new StringBuilder();

         for (byte var6 : var1) {
            var2.append(String.format(Locale.ROOT, "%02x", var6 & 255));
         }

         return var2.toString();
      } catch (Exception var7) {
         throw new IllegalStateException(var7);
      }
   }

   public static byte[] json(JSONObject var0) {
      return var0.toString().getBytes(StandardCharsets.UTF_8);
   }

   public static void validateCoverage(JSONObject var0, OmniProject var1, Map<String, byte[]> var2, int var3) throws IOException {
      String var4 = var0.getString("faction");
      JSONObject var5 = var1.find("factions", var4);
      JSONArray var6 = var0.getJSONArray("claims");
      if (var1.root.getJSONArray("factions").length() == 1 && var6.similar(var5.getJSONArray("claims"))) {
         List var7 = var1.validate(var4);
         if (!var7.isEmpty()) {
            throw new IOException(String.join("\n", var7));
         } else {
            for (Object var9 : var1.root.getJSONArray("npcs")) {
               JSONObject var10 = (JSONObject)var9;
               if (!var10.optBoolean("deployed") || !var4.equals(var10.optString("faction"))) {
                  throw new IOException("INVALID_EXPORTED_MEMBER");
               }
            }

            HashMap<String, HashSet<String>> var22 = new HashMap();

            for (Object var25 : var6) {
               JSONArray var11 = (JSONArray)var25;

               for (int var12 = var11.getInt(2); var12 <= var11.getInt(5); var12++) {
                  for (int var13 = var11.getInt(1); var13 <= var11.getInt(4); var13++) {
                     for (int var14 = var11.getInt(0); var14 <= var11.getInt(3); var14++) {
                        String var15 = "chunks/" + Math.floorDiv(var14, var3) + "_" + Math.floorDiv(var13, var3) + ".json";
                        var22.computeIfAbsent(var15, var0x -> new HashSet<>()).add(var14 + "," + var13 + "," + var12);
                     }
                  }
               }
            }

            HashSet var24 = new HashSet();
            ArrayList<Integer> var26 = new ArrayList();

            for (Entry var29 : var2.entrySet()) {
               if (((String)var29.getKey()).startsWith("chunks/")) {
                  Set var31 = (Set)var22.remove(var29.getKey());
                  if (var31 == null) {
                     throw new IOException("UNEXPECTED_CHUNK: " + (String)var29.getKey());
                  }

                  JSONObject var32 = new JSONObject(new String((byte[])var29.getValue(), StandardCharsets.UTF_8));
                  if (!((String)var29.getKey()).equals("chunks/" + var32.getInt("cx") + "_" + var32.getInt("cy") + ".json")) {
                     throw new IOException("CHUNK_ID_MISMATCH");
                  }

                  for (Object var16 : var32.getJSONArray("tiles")) {
                     JSONObject var17 = (JSONObject)var16;
                     if (!var31.remove(var17.getInt("x") + "," + var17.getInt("y") + "," + var17.getInt("z"))) {
                        throw new IOException("DUPLICATE_OR_UNCLAIMED_TILE");
                     }
                  }

                  if (!var31.isEmpty()) {
                     throw new IOException("MISSING_CLAIMED_TILES: " + (String)var29.getKey());
                  }

                  for (String var18 : new String[]{"vehicles", "animals"}) {
                     for (Object var20 : var32.getJSONArray(var18)) {
                        JSONObject var21 = (JSONObject)var20;
                        if (!contains(var6, var21.getDouble("x"), var21.getDouble("y"), var21.getDouble("z"))) {
                           throw new IOException("ENTITY_OUTSIDE_CLAIM");
                        }

                        if (var18.equals("vehicles")) {
                           if (!var24.add(var21.getInt("id"))) {
                              throw new IOException("DUPLICATE_VEHICLE");
                           }

                           if (var21.has("towing")) {
                              var26.add(var21.getInt("towing"));
                           }
                        }
                     }
                  }
               }
            }

            if (!var22.isEmpty()) {
               throw new IOException("MISSING_CLAIMED_CHUNKS");
            } else {
               for (int var30 : var26) {
                  if (!var24.contains(var30)) {
                     throw new IOException("MISSING_TRAILER");
                  }
               }
            }
         }
      } else {
         throw new IOException("CLAIM_MANIFEST_MISMATCH");
      }
   }

   public static void archive(Path var0, JSONObject var1, Map<String, byte[]> var2) throws IOException {
      JSONObject var3 = new JSONObject();

      for (Entry var5 : var2.entrySet()) {
         var3.put((String)var5.getKey(), digest((byte[])var5.getValue()));
      }

      var1.put("hashes", var3).put("version", 1);
      Path var10 = var0.resolveSibling(var0.getFileName() + ".tmp");
      Files.createDirectories(var0.getParent());

      try (ZipOutputStream var11 = new ZipOutputStream(Files.newOutputStream(var10))) {
         writeEntry(var11, "manifest.json", json(var1));

         for (Entry var7 : var2.entrySet()) {
            writeEntry(var11, (String)var7.getKey(), (byte[])var7.getValue());
         }
      }

      Files.move(var10, var0, StandardCopyOption.REPLACE_EXISTING);
   }

   private static void writeEntry(ZipOutputStream var0, String var1, byte[] var2) throws IOException {
      var0.putNextEntry(new ZipEntry(var1));
      var0.write(var2);
      var0.closeEntry();
   }

   public static Map<String, byte[]> readArchive(Path var0) throws IOException {
      LinkedHashMap var1 = new LinkedHashMap();
      int var2 = 0;
      ZipInputStream var3 = new ZipInputStream(Files.newInputStream(var0));

      ZipEntry var4;
      try {
         while ((var4 = var3.getNextEntry()) != null) {
            if (var1.size() > 65536 || var4.isDirectory() || var4.getName().contains("..") || var4.getName().startsWith("/") || var4.getName().contains("\\")) {
               throw new IOException("Invalid archive entry");
            }

            ByteArrayOutputStream var5 = new ByteArrayOutputStream();
            byte[] var6 = new byte[8192];

            int var7;
            while ((var7 = var3.read(var6)) != -1) {
               var2 += var7;
               if (var2 > 536870912) {
                  throw new IOException("Archive exceeds size limit");
               }

               var5.write(var6, 0, var7);
            }

            if (var1.put(var4.getName(), var5.toByteArray()) != null) {
               throw new IOException("Duplicate archive entry");
            }
         }
      } catch (Throwable var9) {
         try {
            var3.close();
         } catch (Throwable var8) {
            var9.addSuppressed(var8);
         }

         throw var9;
      }

      var3.close();
      if (!var1.containsKey("manifest.json")) {
         throw new IOException("Missing manifest");
      } else {
         JSONObject var10 = new JSONObject(new String((byte[])var1.get("manifest.json"), StandardCharsets.UTF_8));
         if (var10.getInt("version") != 1) {
            throw new IOException("Unsupported addon version");
         } else {
            JSONObject var11 = var10.getJSONObject("hashes");
            if (var11.length() != var1.size() - 1) {
               throw new IOException("Unlisted archive entry");
            } else {
               for (String var13 : var11.keySet()) {
                  if (!var1.containsKey(var13) || !digest((byte[])var1.get(var13)).equals(var11.getString(var13))) {
                     throw new IOException("Checksum mismatch: " + var13);
                  }
               }

               return var1;
            }
         }
      }
   }
}
