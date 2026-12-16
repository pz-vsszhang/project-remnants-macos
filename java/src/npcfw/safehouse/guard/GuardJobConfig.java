package npcfw.safehouse.guard;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

public final class GuardJobConfig {
   public static final int MAX_POST_SIZE = 3;
   public static final int MAX_ROUTE_TILES = 4096;
   public static final int MAX_ISSUED_MAGAZINES = 20;
   private static final int MAX_ITEM_TYPE_LENGTH = 1024;
   private GuardJobConfig.Focus focus = GuardJobConfig.Focus.GUARD_POST;
   private GuardJobConfig.GuardPost guardPost;
   private final ArrayList<GuardJobConfig.RouteTile> patrolRoute = new ArrayList<>();
   private String selectedFirearmType = "";
   private int requestedMagazineCount = 1;
   private int issuedFirearmItemId = -1;
   private String issuedFirearmType = "";

   public GuardJobConfig.Focus getFocus() {
      return this.focus;
   }

   public void setFocus(GuardJobConfig.Focus var1) {
      if (var1 == null) {
         throw new IllegalArgumentException("Guard focus is required");
      } else {
         this.focus = var1;
      }
   }

   public GuardJobConfig.GuardPost getGuardPost() {
      return this.guardPost;
   }

   public boolean hasGuardPost() {
      return this.guardPost != null;
   }

   public void setGuardPost(int var1, int var2, int var3, int var4, int var5) {
      this.guardPost = new GuardJobConfig.GuardPost(var1, var2, var3, var4, var5);
   }

   public void ensureGuardPostAt(float var1, float var2, float var3) {
      if (this.guardPost == null) {
         this.setGuardPost(floorTile(var1), floorTile(var2), floorTile(var1), floorTile(var2), floorTile(var3));
      }
   }

   public void clearGuardPost() {
      this.guardPost = null;
   }

   public List<GuardJobConfig.RouteTile> getPatrolRoute() {
      return Collections.unmodifiableList(new ArrayList<>(this.patrolRoute));
   }

   public void setPatrolRoute(List<GuardJobConfig.RouteTile> var1) {
      ArrayList var2 = validateRoute(var1);
      this.patrolRoute.clear();
      this.patrolRoute.addAll(var2);
   }

   public void clearPatrolRoute() {
      this.patrolRoute.clear();
   }

   public boolean hasPatrolRoute() {
      return !this.patrolRoute.isEmpty();
   }

   public boolean isPatrolRouteClosed() {
      return this.patrolRoute.size() >= 3 && this.patrolRoute.get(this.patrolRoute.size() - 1).isAdjacent(this.patrolRoute.get(0));
   }

   public String getSelectedFirearmType() {
      return this.selectedFirearmType;
   }

   public void setSelectedFirearmType(String var1) {
      this.selectedFirearmType = validateItemType(var1, true);
   }

   public int getRequestedMagazineCount() {
      return this.requestedMagazineCount;
   }

   public void setRequestedMagazineCount(int var1) {
      if (var1 >= 1 && var1 <= 20) {
         this.requestedMagazineCount = var1;
      } else {
         throw new IllegalArgumentException("Issued magazine count must be between 1 and 20");
      }
   }

   public int getIssuedFirearmItemId() {
      return this.issuedFirearmItemId;
   }

   public String getIssuedFirearmType() {
      return this.issuedFirearmType;
   }

   public boolean hasIssuedFirearm() {
      return this.issuedFirearmItemId >= 0;
   }

   public void markIssuedFirearm(int var1, String var2) {
      if (var1 < 0) {
         throw new IllegalArgumentException("Issued firearm item ID is invalid");
      } else {
         String var3 = validateItemType(var2, false);
         this.issuedFirearmItemId = var1;
         this.issuedFirearmType = var3;
      }
   }

   public void clearIssuedFirearm() {
      this.issuedFirearmItemId = -1;
      this.issuedFirearmType = "";
   }

   public void save(DataOutputStream var1) throws IOException {
      var1.writeUTF(this.focus.name());
      var1.writeBoolean(this.guardPost != null);
      if (this.guardPost != null) {
         var1.writeInt(this.guardPost.minX);
         var1.writeInt(this.guardPost.minY);
         var1.writeInt(this.guardPost.maxX);
         var1.writeInt(this.guardPost.maxY);
         var1.writeInt(this.guardPost.z);
      }

      var1.writeInt(this.patrolRoute.size());

      for (GuardJobConfig.RouteTile var3 : this.patrolRoute) {
         var1.writeInt(var3.x);
         var1.writeInt(var3.y);
         var1.writeInt(var3.z);
      }

      var1.writeUTF(this.selectedFirearmType);
      var1.writeInt(this.requestedMagazineCount);
      var1.writeInt(this.issuedFirearmItemId);
      var1.writeUTF(this.issuedFirearmType);
   }

   public static GuardJobConfig load(DataInputStream var0) throws IOException {
      GuardJobConfig var1 = new GuardJobConfig();
      GuardJobConfig.Focus var2 = GuardJobConfig.Focus.fromString(var0.readUTF());
      if (var2 == null) {
         throw new IOException("Invalid guard focus");
      } else {
         var1.focus = var2;
         if (var0.readBoolean()) {
            try {
               var1.guardPost = new GuardJobConfig.GuardPost(var0.readInt(), var0.readInt(), var0.readInt(), var0.readInt(), var0.readInt());
            } catch (IllegalArgumentException var8) {
               throw new IOException("Invalid guard post", var8);
            }
         }

         int var3 = var0.readInt();
         if (var3 >= 0 && var3 <= 4096) {
            ArrayList var4 = new ArrayList(var3);

            for (int var5 = 0; var5 < var3; var5++) {
               var4.add(new GuardJobConfig.RouteTile(var0.readInt(), var0.readInt(), var0.readInt()));
            }

            try {
               ArrayList var10 = validateRouteShape(var4);
               if (keepsOneTileWidth(var10)) {
                  var1.patrolRoute.addAll(var10);
               } else {
                  System.out.println("[NPCFW] Cleared a legacy patrol route that had touching parallel sections.");
               }

               var1.setSelectedFirearmType(var0.readUTF());
               var1.setRequestedMagazineCount(var0.readInt());
               int var6 = var0.readInt();
               String var7 = var0.readUTF();
               if (var6 >= 0) {
                  var1.markIssuedFirearm(var6, var7);
               } else if (var6 != -1 || !var7.isEmpty()) {
                  throw new IllegalArgumentException("Invalid issued firearm identity");
               }

               return var1;
            } catch (IllegalArgumentException var9) {
               throw new IOException("Invalid guard configuration", var9);
            }
         } else {
            throw new IOException("Invalid guard patrol route size: " + var3);
         }
      }
   }

   private static ArrayList<GuardJobConfig.RouteTile> validateRoute(List<GuardJobConfig.RouteTile> var0) {
      ArrayList var1 = validateRouteShape(var0);
      if (!keepsOneTileWidth(var1)) {
         throw new IllegalArgumentException("Guard patrol route needs a one-tile gap between parallel sections");
      } else {
         return var1;
      }
   }

   private static ArrayList<GuardJobConfig.RouteTile> validateRouteShape(List<GuardJobConfig.RouteTile> var0) {
      ArrayList var1 = new ArrayList();
      if (var0 != null && !var0.isEmpty()) {
         if (var0.size() > 4096) {
            throw new IllegalArgumentException("Guard patrol route exceeds 4096 tiles");
         } else {
            HashSet var2 = new HashSet();
            GuardJobConfig.RouteTile var3 = null;

            for (GuardJobConfig.RouteTile var5 : var0) {
               if (var5 == null) {
                  throw new IllegalArgumentException("Guard patrol route contains a null tile");
               }

               if (!var2.add(var5)) {
                  throw new IllegalArgumentException("Guard patrol route cannot visit the same tile twice");
               }

               if (var3 != null && !var3.isAdjacent(var5)) {
                  throw new IllegalArgumentException("Guard patrol route must be an ordered, connected, one-tile-wide path");
               }

               var1.add(var5);
               var3 = var5;
            }

            return var1;
         }
      } else {
         return var1;
      }
   }

   private static boolean keepsOneTileWidth(List<GuardJobConfig.RouteTile> var0) {
      if (var0 != null && var0.size() > 2) {
         HashMap var1 = new HashMap();

         for (int var2 = 0; var2 < var0.size(); var2++) {
            var1.put((GuardJobConfig.RouteTile)var0.get(var2), var2);
         }

         int var13 = var0.size() - 1;

         for (int var3 = 0; var3 < var0.size(); var3++) {
            GuardJobConfig.RouteTile var4 = (GuardJobConfig.RouteTile)var0.get(var3);
            GuardJobConfig.RouteTile[] var5 = new GuardJobConfig.RouteTile[]{
               new GuardJobConfig.RouteTile(var4.x - 1, var4.y, var4.z),
               new GuardJobConfig.RouteTile(var4.x + 1, var4.y, var4.z),
               new GuardJobConfig.RouteTile(var4.x, var4.y - 1, var4.z),
               new GuardJobConfig.RouteTile(var4.x, var4.y + 1, var4.z)
            };

            for (GuardJobConfig.RouteTile var9 : var5) {
               Integer var10 = (Integer)var1.get(var9);
               if (var10 != null) {
                  boolean var11 = Math.abs(var3 - var10) == 1;
                  boolean var12 = var3 == 0 && var10 == var13 || var10 == 0 && var3 == var13;
                  if (!var11 && !var12) {
                     return false;
                  }
               }
            }
         }

         return true;
      } else {
         return true;
      }
   }

   private static String validateItemType(String var0, boolean var1) {
      String var2 = var0 != null ? var0.trim() : "";
      if (!var1 && var2.isEmpty()) {
         throw new IllegalArgumentException("Firearm full type is required");
      } else if (var2.length() > 1024) {
         throw new IllegalArgumentException("Firearm full type is too long");
      } else {
         return var2;
      }
   }

   private static int floorTile(float var0) {
      return (int)Math.floor(var0);
   }

   public static enum Focus {
      GUARD_POST,
      PATROL;

      public static GuardJobConfig.Focus fromString(String var0) {
         if (var0 == null) {
            return null;
         } else {
            try {
               return valueOf(var0.trim().toUpperCase());
            } catch (IllegalArgumentException var2) {
               return null;
            }
         }
      }
   }

   public static final class GuardPost {
      private final int minX;
      private final int minY;
      private final int maxX;
      private final int maxY;
      private final int z;

      public GuardPost(int var1, int var2, int var3, int var4, int var5) {
         this.minX = Math.min(var1, var3);
         this.minY = Math.min(var2, var4);
         this.maxX = Math.max(var1, var3);
         this.maxY = Math.max(var2, var4);
         this.z = var5;
         if (this.width() > 3 || this.height() > 3) {
            throw new IllegalArgumentException("Guard post must be between 1x1 and 3x3");
         }
      }

      public int getMinX() {
         return this.minX;
      }

      public int getMinY() {
         return this.minY;
      }

      public int getMaxX() {
         return this.maxX;
      }

      public int getMaxY() {
         return this.maxY;
      }

      public int getZ() {
         return this.z;
      }

      public int width() {
         return this.maxX - this.minX + 1;
      }

      public int height() {
         return this.maxY - this.minY + 1;
      }

      public int tileCount() {
         return this.width() * this.height();
      }

      public boolean contains(int var1, int var2, int var3) {
         return var3 == this.z && var1 >= this.minX && var1 <= this.maxX && var2 >= this.minY && var2 <= this.maxY;
      }
   }

   public static final class RouteTile {
      private final int x;
      private final int y;
      private final int z;

      public RouteTile(int var1, int var2, int var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }

      public int getX() {
         return this.x;
      }

      public int getY() {
         return this.y;
      }

      public int getZ() {
         return this.z;
      }

      public boolean isAdjacent(GuardJobConfig.RouteTile var1) {
         return var1 != null && this.z == var1.z && Math.abs(this.x - var1.x) + Math.abs(this.y - var1.y) == 1;
      }

      @Override
      public boolean equals(Object var1) {
         if (this == var1) {
            return true;
         } else if (!(var1 instanceof GuardJobConfig.RouteTile)) {
            return false;
         } else {
            GuardJobConfig.RouteTile var2 = (GuardJobConfig.RouteTile)var1;
            return this.x == var2.x && this.y == var2.y && this.z == var2.z;
         }
      }

      @Override
      public int hashCode() {
         int var1 = this.x;
         var1 = 31 * var1 + this.y;
         return 31 * var1 + this.z;
      }
   }
}
