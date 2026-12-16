package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.KahluaTableIterator;
import zombie.Lua.LuaManager;

public final class FarmingCatalog {
   private static final FarmingCatalog INSTANCE = new FarmingCatalog();
   private static final long REFRESH_MS = 5000L;
   private FarmingCatalog.Snapshot cached = FarmingCatalog.Snapshot.unavailable();
   private long refreshAfterMs;

   public static FarmingCatalog getInstance() {
      return INSTANCE;
   }

   private FarmingCatalog() {
   }

   public synchronized FarmingCatalog.Snapshot snapshot() {
      long var1 = System.currentTimeMillis();
      if (var1 < this.refreshAfterMs) {
         return this.cached;
      } else {
         this.cached = this.inspect();
         this.refreshAfterMs = var1 + 5000L;
         return this.cached;
      }
   }

   public synchronized void invalidate() {
      this.cached = FarmingCatalog.Snapshot.unavailable();
      this.refreshAfterMs = 0L;
   }

   private FarmingCatalog.Snapshot inspect() {
      try {
         if (LuaManager.env == null) {
            return FarmingCatalog.Snapshot.unavailable();
         } else {
            Object var1 = LuaManager.env.rawget("farming_vegetableconf");
            if (!(var1 instanceof KahluaTable)) {
               return FarmingCatalog.Snapshot.unavailable();
            } else {
               Object var2 = ((KahluaTable)var1).rawget("props");
               if (!(var2 instanceof KahluaTable)) {
                  return FarmingCatalog.Snapshot.unavailable();
               } else {
                  ArrayList<CropDefinition> var3 = new ArrayList();
                  KahluaTableIterator var4 = ((KahluaTable)var2).iterator();

                  while (var4.advance()) {
                     Object var5 = var4.getKey();
                     Object var6 = var4.getValue();
                     if (var5 != null && var6 instanceof KahluaTable) {
                        String var7 = var5.toString().trim();
                        if (!var7.isEmpty()) {
                           KahluaTable var8 = (KahluaTable)var6;
                           var3.add(
                              new FarmingCatalog.CropDefinition(
                                 var7,
                                 displayName(var7, var8),
                                 strings(var8.rawget("seedTypes"), var8.rawget("seedName")),
                                 stringValue(var8.rawget("seedName")),
                                 firstString(var8.rawget("vegetableName"), var8.rawget("vegetable")),
                                 intValue(var8.rawget("waterNeeded")),
                                 intValue(var8.rawget("waterLvlMax")),
                                 booleanValue(var8.rawget("growBack"))
                              )
                           );
                        }
                     }
                  }

                  var3.sort(Comparator.comparing(var0 -> var0.displayName.toLowerCase(Locale.ROOT)));
                  return new FarmingCatalog.Snapshot(true, var3);
               }
            }
         }
      } catch (Throwable var9) {
         return FarmingCatalog.Snapshot.unavailable();
      }
   }

   private static String displayName(String var0, KahluaTable var1) {
      String var2 = stringValue(var1.rawget("name"));
      if (var2 != null && !var2.isEmpty()) {
         return var2;
      } else {
         StringBuilder var3 = new StringBuilder();

         for (int var4 = 0; var4 < var0.length(); var4++) {
            char var5 = var0.charAt(var4);
            if (var4 > 0 && Character.isUpperCase(var5) && Character.isLowerCase(var0.charAt(var4 - 1))) {
               var3.append(' ');
            }

            var3.append(var5);
         }

         return var3.toString();
      }
   }

   private static List<String> strings(Object var0, Object var1) {
      ArrayList var2 = new ArrayList();
      if (var0 instanceof KahluaTable) {
         KahluaTableIterator var3 = ((KahluaTable)var0).iterator();

         while (var3.advance()) {
            String var4 = stringValue(var3.getValue());
            if (var4 != null && !var4.isEmpty()) {
               var2.add(var4);
            }
         }
      }

      if (var2.isEmpty()) {
         String var5 = stringValue(var1);
         if (var5 != null && !var5.isEmpty()) {
            var2.add(var5);
         }
      }

      return Collections.unmodifiableList(var2);
   }

   private static String stringValue(Object var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = var0.toString().trim();
         return var1.isEmpty() ? null : var1;
      }
   }

   private static String firstString(Object var0, Object var1) {
      String var2 = stringValue(var0);
      return var2 != null ? var2 : stringValue(var1);
   }

   private static int intValue(Object var0) {
      return var0 instanceof Number ? ((Number)var0).intValue() : 0;
   }

   private static boolean booleanValue(Object var0) {
      return Boolean.TRUE.equals(var0) || var0 instanceof Number && ((Number)var0).intValue() != 0;
   }

   public static final class CropDefinition {
      public final String id;
      public final String displayName;
      public final List<String> seedTypes;
      public final String seedOutputType;
      public final String vegetableType;
      public final int waterNeeded;
      public final int waterMaximum;
      public final boolean growsBack;

      private CropDefinition(String var1, String var2, List<String> var3, String var4, String var5, int var6, int var7, boolean var8) {
         this.id = var1;
         this.displayName = var2;
         this.seedTypes = var3;
         this.seedOutputType = var4;
         this.vegetableType = var5;
         this.waterNeeded = var6;
         this.waterMaximum = var7;
         this.growsBack = var8;
      }
   }

   public static final class Snapshot {
      public final boolean available;
      public final List<FarmingCatalog.CropDefinition> crops;
      private final Set<String> normalizedIds;

      private Snapshot(boolean var1, List<FarmingCatalog.CropDefinition> var2) {
         this.available = var1;
         this.crops = Collections.unmodifiableList(new ArrayList<>(var2));
         HashSet var3 = new HashSet();

         for (FarmingCatalog.CropDefinition var5 : var2) {
            var3.add(var5.id.toLowerCase(Locale.ROOT));
         }

         this.normalizedIds = Collections.unmodifiableSet(var3);
      }

      public boolean contains(String var1) {
         return var1 != null && this.normalizedIds.contains(var1.trim().toLowerCase(Locale.ROOT));
      }

      public FarmingCatalog.CropDefinition byId(String var1) {
         if (var1 == null) {
            return null;
         } else {
            String var2 = var1.trim();

            for (FarmingCatalog.CropDefinition var4 : this.crops) {
               if (var4.id.equalsIgnoreCase(var2)) {
                  return var4;
               }
            }

            return null;
         }
      }

      public FarmingCatalog.CropDefinition forSeedType(String var1) {
         if (var1 == null) {
            return null;
         } else {
            for (FarmingCatalog.CropDefinition var3 : this.crops) {
               for (String var5 : var3.seedTypes) {
                  if (var1.equalsIgnoreCase(var5)) {
                     return var3;
                  }
               }
            }

            return null;
         }
      }

      public FarmingCatalog.CropDefinition forFarmingOutputType(String var1) {
         FarmingCatalog.CropDefinition var2 = this.forSeedType(var1);
         if (var2 != null) {
            return var2;
         } else if (var1 == null) {
            return null;
         } else {
            for (FarmingCatalog.CropDefinition var4 : this.crops) {
               if (var1.equalsIgnoreCase(var4.seedOutputType)) {
                  return var4;
               }
            }

            return null;
         }
      }

      private static FarmingCatalog.Snapshot unavailable() {
         return new FarmingCatalog.Snapshot(false, Collections.emptyList());
      }
   }
}
