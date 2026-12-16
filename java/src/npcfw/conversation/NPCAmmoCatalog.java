package npcfw.conversation;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import zombie.scripting.ScriptManager;
import zombie.scripting.objects.Item;
import zombie.scripting.objects.ItemType;

public final class NPCAmmoCatalog {
   private static final Field MAGAZINE_TYPE = magazineTypeField();
   private static final NPCAmmoCatalog.Catalog EMPTY = new NPCAmmoCatalog.Catalog(Collections.emptyList());
   private static final NPCAmmoCatalog.CatalogCache LIVE = new NPCAmmoCatalog.CatalogCache(() -> ScriptManager.instance.getAllItems());

   private NPCAmmoCatalog() {
   }

   public static Set<String> magazineTypes(String var0) {
      return LIVE.current(System.currentTimeMillis()).magazineTypes(var0);
   }

   public static boolean matchesMagazine(String var0, String var1) {
      return LIVE.current(System.currentTimeMillis()).matchesMagazine(var0, var1);
   }

   public static void reset() {
      LIVE.reset();
   }

   public static NPCAmmoCatalog.Catalog fromItems(List<Item> var0) {
      if (var0 != null && !var0.isEmpty()) {
         LinkedHashMap<String, Definition> var1 = new LinkedHashMap();

         for (Item var3 : var0) {
            if (var3 != null && !var3.getObsolete() && (var3.getModule() == null || !var3.getModule().disabled)) {
               String var4 = safe(var3.getFullName());
               if (!var4.isEmpty()) {
                  boolean var5 = var3.getItemType() == ItemType.WEAPON;
                  boolean var6 = !var5 && var3.getItemType() == ItemType.NORMAL && var3.maxAmmo > 0 && var3.getAmmoType() != null;
                  String var7 = var5 && var3.isRanged() ? magazineType(var3) : "";
                  var1.put(var4.toLowerCase(Locale.ROOT), new NPCAmmoCatalog.Definition(var4, safe(var3.getName()), safe(var3.getDisplayName()), var6, var7));
               }
            }
         }

         LinkedHashMap<String, List<Definition>> var8 = new LinkedHashMap();

         for (NPCAmmoCatalog.Definition var11 : var1.values()) {
            if (var11.magazine) {
               var8.computeIfAbsent(var11.name.toLowerCase(Locale.ROOT), var0x -> new ArrayList<>()).add(var11);
            }
         }

         ArrayList var10 = new ArrayList();

         for (NPCAmmoCatalog.Definition var13 : var1.values()) {
            String var14 = var13.magazine ? var13.fullType : linkedMagazine(var13, var1, var8);
            if (!var14.isEmpty()) {
               var10.add(new NPCAmmoCatalog.Entry(var13, var14));
            }
         }

         return new NPCAmmoCatalog.Catalog(var10);
      } else {
         return EMPTY;
      }
   }

   private static String linkedMagazine(
      NPCAmmoCatalog.Definition var0, Map<String, NPCAmmoCatalog.Definition> var1, Map<String, List<NPCAmmoCatalog.Definition>> var2
   ) {
      String var3 = var0.linked;
      if (var3.isEmpty()) {
         return "";
      } else {
         NPCAmmoCatalog.Definition var4;
         if (var3.indexOf(46) >= 0) {
            var4 = (NPCAmmoCatalog.Definition)var1.get(var3.toLowerCase(Locale.ROOT));
         } else {
            int var5 = var0.fullType.lastIndexOf(46);
            String var6 = var5 < 0 ? var3 : var0.fullType.substring(0, var5 + 1) + var3;
            var4 = (NPCAmmoCatalog.Definition)var1.get(var6.toLowerCase(Locale.ROOT));
            if (var4 == null) {
               List var7 = (List)var2.get(var3.toLowerCase(Locale.ROOT));
               var4 = var7 != null && var7.size() == 1 ? (NPCAmmoCatalog.Definition)var7.get(0) : null;
            }
         }

         return var4 != null && var4.magazine ? var4.fullType : "";
      }
   }

   private static Field magazineTypeField() {
      try {
         Field var0 = Item.class.getDeclaredField("magazineType");
         return var0.trySetAccessible() ? var0 : null;
      } catch (RuntimeException | ReflectiveOperationException var1) {
         return null;
      }
   }

   private static String magazineType(Item var0) {
      if (MAGAZINE_TYPE == null) {
         return "";
      } else {
         try {
            return safe((String)MAGAZINE_TYPE.get(var0));
         } catch (RuntimeException | IllegalAccessException var2) {
            return "";
         }
      }
   }

   private static String safe(String var0) {
      return var0 == null ? "" : var0.trim();
   }

   private static String normalize(String var0) {
      return safe(var0).toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
   }

   private static String itemQuery(String var0) {
      return var0.replaceFirst("^(?:the |a |an )", "")
         .replaceFirst("^(?:magazines?|mags?|clips?) for (?:the )?", "")
         .replaceFirst("(?:^|\\s+)(?:compatible )?(?:magazines?|mags?|clips?)$", "")
         .trim();
   }

   public static final class Catalog {
      private static final int MAX_QUERIES = 128;
      private final List<NPCAmmoCatalog.Entry> entries;
      private final Map<String, String> exactTypes = new LinkedHashMap<>();
      private final Map<String, Set<String>> queries = new LinkedHashMap<>();

      private Catalog(List<NPCAmmoCatalog.Entry> var1) {
         this.entries = Collections.unmodifiableList(new ArrayList<>(var1));

         for (NPCAmmoCatalog.Entry var3 : var1) {
            this.exactTypes.put(var3.fullType.toLowerCase(Locale.ROOT), var3.magazine);
         }
      }

      public synchronized Set<String> magazineTypes(String var1) {
         String var2 = NPCAmmoCatalog.safe(var1).toLowerCase(Locale.ROOT);
         if (!var2.isEmpty() && var2.length() <= 160) {
            Set var3 = this.queries.get(var2);
            if (var3 != null) {
               return var3;
            } else {
               Set var4 = this.resolve(var2);

               while (this.queries.size() >= 128) {
                  this.queries.remove(this.queries.keySet().iterator().next());
               }

               this.queries.put(var2, var4);
               return var4;
            }
         } else {
            return Collections.emptySet();
         }
      }

      public boolean matchesMagazine(String var1, String var2) {
         if (var2 == null) {
            return false;
         } else {
            for (String var4 : this.magazineTypes(var1)) {
               if (var4.equalsIgnoreCase(var2.trim())) {
                  return true;
               }
            }

            return false;
         }
      }

      private Set<String> resolve(String var1) {
         String var2 = this.exactTypes.get(var1);
         if (var2 != null) {
            return Collections.singleton(var2);
         } else if (var1.matches("[\\p{L}_][\\p{L}\\p{N}_]*\\.[\\p{L}\\p{N}_-]+")) {
            return Collections.emptySet();
         } else {
            String var3 = NPCAmmoCatalog.itemQuery(NPCAmmoCatalog.normalize(var1));
            if (var3.isEmpty()) {
               return Collections.emptySet();
            } else {
               String[] var4 = var3.split(" ");
               String var5 = var3.replace(" ", "");
               int var6 = 0;
               LinkedHashSet var7 = new LinkedHashSet();

               for (NPCAmmoCatalog.Entry var9 : this.entries) {
                  int var10 = var9.score(var3, var4, var5);
                  if (var10 != 0 && var10 >= var6) {
                     if (var10 > var6) {
                        var7.clear();
                        var6 = var10;
                     }

                     var7.add(var9.magazine);
                  }
               }

               return var7.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(var7);
            }
         }
      }
   }

   static final class CatalogCache {
      private final Supplier<List<Item>> items;
      private volatile NPCAmmoCatalog.Catalog cached;
      private long retryAt;

      CatalogCache(Supplier<List<Item>> var1) {
         this.items = var1;
      }

      NPCAmmoCatalog.Catalog current(long var1) {
         NPCAmmoCatalog.Catalog var3 = this.cached;
         if (var3 != null) {
            return var3;
         } else {
            synchronized (this) {
               if (this.cached != null) {
                  return this.cached;
               } else if (var1 < this.retryAt) {
                  return NPCAmmoCatalog.EMPTY;
               } else {
                  this.retryAt = var1 + 1000L;

                  try {
                     List var5 = this.items.get();
                     if (var5 != null && !var5.isEmpty()) {
                        this.cached = NPCAmmoCatalog.fromItems(var5);
                     }
                  } catch (LinkageError | RuntimeException var7) {
                     return NPCAmmoCatalog.EMPTY;
                  }

                  return this.cached == null ? NPCAmmoCatalog.EMPTY : this.cached;
               }
            }
         }
      }

      synchronized void reset() {
         this.cached = null;
         this.retryAt = 0L;
      }
   }

   private static final class Definition {
      final String fullType;
      final String name;
      final String displayName;
      final String linked;
      final boolean magazine;

      Definition(String var1, String var2, String var3, boolean var4, String var5) {
         this.fullType = var1;
         this.name = var2;
         this.displayName = var3;
         this.magazine = var4;
         this.linked = var5;
      }
   }

   private static final class Entry {
      final String fullType;
      final String magazine;
      final Set<String> aliases = new LinkedHashSet<>();

      Entry(NPCAmmoCatalog.Definition var1, String var2) {
         this.fullType = var1.fullType;
         this.magazine = var2;

         for (String var6 : new String[]{var1.fullType, var1.name, var1.displayName}) {
            String var7 = NPCAmmoCatalog.itemQuery(NPCAmmoCatalog.normalize(var6));
            if (!var7.isEmpty()) {
               this.aliases.add(var7);
            }
         }
      }

      int score(String var1, String[] var2, String var3) {
         int var4 = 0;

         for (String var6 : this.aliases) {
            if (var6.equals(var1) || var6.replace(" ", "").equals(var3)) {
               return 3;
            }

            String var7 = " " + var6 + " ";
            if (var7.contains(" " + var1 + " ")) {
               var4 = Math.max(var4, 2);
            } else {
               boolean var8 = true;
               String[] var9 = var2;
               int var10 = var2.length;
               int var11 = 0;

               while (true) {
                  if (var11 < var10) {
                     String var12 = var9[var11];
                     if (var7.contains(" " + var12 + " ")) {
                        var11++;
                        continue;
                     }

                     var8 = false;
                  }

                  if (var8) {
                     var4 = Math.max(var4, 1);
                  }
                  break;
               }
            }
         }

         return var4;
      }
   }
}
