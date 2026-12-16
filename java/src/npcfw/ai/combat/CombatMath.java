package npcfw.ai.combat;

import java.util.ArrayList;
import npcfw.nav.NavGrid;
import npcfw.nav.NavPath;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoMovingObject;
import zombie.iso.LosUtil;
import zombie.iso.Vector2;

public final class CombatMath {
   private static final float SELF_DEFENSE_RANGE = 1.6F;

   private CombatMath() {
   }

   public static boolean isLocalZombieMelee(IsoPlayer var0, IsoMovingObject var1) {
      if (var0 == null || !(var1 instanceof IsoZombie) || !CombatTargetState.isCombatAttackable(var1) || NavGrid.levelOf(var0) != NavGrid.levelOf(var1)) {
         return false;
      } else if (var0.getPrimaryHandItem() instanceof HandWeapon && ((HandWeapon)var0.getPrimaryHandItem()).isRanged()) {
         return false;
      } else {
         float var2 = var1.getX() - var0.getX();
         float var3 = var1.getY() - var0.getY();
         return var2 * var2 + var3 * var3 <= 9.0F && !needsDetour(var0, var1);
      }
   }

   public static boolean needsDetour(IsoPlayer var0, IsoMovingObject var1) {
      if (var0 != null && var1 != null) {
         try {
            return NavGrid.levelOf(var0) != NavGrid.levelOf(var1)
               ? true
               : !NavPath.corridorWalkable(var0.getX(), var0.getY(), var1.getX(), var1.getY(), NavGrid.levelOf(var0));
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean holdFormationInsteadOfChasing(IsoPlayer var0, IsoMovingObject var1, IsoMovingObject var2, boolean var3) {
      if (var0 == null || var1 == null || var2 == null) {
         return false;
      } else if (var3) {
         return false;
      } else {
         float var4 = var2.getX() - var0.getX();
         float var5 = var2.getY() - var0.getY();
         return var4 * var4 + var5 * var5 <= 2.5600002F ? false : needsDetour(var0, var2);
      }
   }

   public static float distance(IsoMovingObject var0, IsoMovingObject var1) {
      float var2 = var0.getX() - var1.getX();
      float var3 = var0.getY() - var1.getY();
      return (float)Math.sqrt(var2 * var2 + var3 * var3);
   }

   public static double checkForSurround(IsoPlayer var0, ArrayList<IsoZombie> var1, IsoMovingObject var2) {
      double var3 = 0.0;
      Vector2 var5 = var0.getForwardDirection();

      for (int var6 = 0; var6 < var1.size(); var6++) {
         IsoZombie var7 = (IsoZombie)var1.get(var6);
         if (var7 != var2) {
            float var8 = var7.getX() - var0.getX();
            float var9 = var7.getY() - var0.getY();
            float var10 = (float)Math.sqrt(var8 * var8 + var9 * var9);
            if (!(var10 < 0.001F)) {
               float var11 = var8 / var10;
               float var12 = var9 / var10;
               float var13 = var5.x * var11 + var5.y * var12;
               var13 = Math.max(-1.0F, Math.min(1.0F, var13));
               double var14 = Math.toDegrees(Math.acos(var13));
               if (var14 > var3) {
                  var3 = var14;
               }
            }
         }
      }

      return var3;
   }

   public static Vector2 getEscapeVector(IsoPlayer var0, ArrayList<IsoZombie> var1) {
      if (var1.isEmpty()) {
         return new Vector2(0.0F, 0.0F);
      } else if (var1.size() == 1) {
         IsoZombie var17 = (IsoZombie)var1.get(0);
         Vector2 var3 = new Vector2(var0.getX() - var17.getX(), var0.getY() - var17.getY());
         var3.normalize();
         return var3;
      } else {
         double var2 = Double.MIN_VALUE;
         float var4 = 0.0F;
         float var5 = 0.0F;

         for (int var6 = 0; var6 < var1.size(); var6++) {
            float var7 = ((IsoZombie)var1.get(var6)).getX() - var0.getX();
            float var8 = ((IsoZombie)var1.get(var6)).getY() - var0.getY();
            float var9 = (float)Math.sqrt(var7 * var7 + var8 * var8);
            if (!(var9 < 0.001F)) {
               var7 /= var9;
               var8 /= var9;

               for (int var10 = var6 + 1; var10 < var1.size(); var10++) {
                  float var11 = ((IsoZombie)var1.get(var10)).getX() - var0.getX();
                  float var12 = ((IsoZombie)var1.get(var10)).getY() - var0.getY();
                  float var13 = (float)Math.sqrt(var11 * var11 + var12 * var12);
                  if (!(var13 < 0.001F)) {
                     var11 /= var13;
                     var12 /= var13;
                     float var14 = var7 * var11 + var8 * var12;
                     var14 = Math.max(-1.0F, Math.min(1.0F, var14));
                     double var15 = Math.toDegrees(Math.acos(var14));
                     if (var15 > var2) {
                        var2 = var15;
                        var4 = -(var7 + var11);
                        var5 = -(var8 + var12);
                     }
                  }
               }
            }
         }

         float var18 = (float)Math.sqrt(var4 * var4 + var5 * var5);
         if (var18 < 0.001F) {
            IsoZombie var20 = (IsoZombie)var1.get(0);
            return new Vector2(var0.getX() - var20.getX(), var0.getY() - var20.getY());
         } else {
            return new Vector2(var4 / var18, var5 / var18);
         }
      }
   }

   public static Vector2 adjustForWalls(IsoPlayer var0, Vector2 var1, double var2) {
      if (var1.getLength() < 0.01F) {
         return var1;
      } else {
         int var4 = (int)var0.getX();
         int var5 = (int)var0.getY();
         int var6 = (int)var0.getZ();
         int var7 = (int)(var0.getX() + var1.x * 3.0F);
         int var8 = (int)(var0.getY() + var1.y * 3.0F);

         try {
            if (!LosUtil.lineClearCollide(var4, var5, var6, var7, var8, var6, true)) {
               return var1;
            }
         } catch (Exception var25) {
            return var1;
         }

         double var9 = Math.min(180.0, 360.0 - var2);
         double var11 = var9 / 6.0;

         for (byte var13 = 1; var13 >= -1; var13 -= 2) {
            for (int var14 = 1; var14 <= 3; var14++) {
               double var15 = Math.toRadians(var13 * var11 * var14);
               float var17 = (float)Math.cos(var15);
               float var18 = (float)Math.sin(var15);
               float var19 = var1.x * var17 - var1.y * var18;
               float var20 = var1.x * var18 + var1.y * var17;
               int var21 = (int)(var0.getX() + var19 * 3.0F);
               int var22 = (int)(var0.getY() + var20 * 3.0F);

               try {
                  if (!LosUtil.lineClearCollide(var4, var5, var6, var21, var22, var6, true)) {
                     float var23 = (float)Math.sqrt(var19 * var19 + var20 * var20);
                     return new Vector2(var19 / var23, var20 / var23);
                  }
               } catch (Exception var24) {
                  break;
               }
            }
            break;
         }

         return var1;
      }
   }

   public static boolean shouldRepulse(IsoPlayer var0, ArrayList<IsoPlayer> var1) {
      if (var1 != null && !var1.isEmpty()) {
         for (int var2 = 0; var2 < var1.size(); var2++) {
            IsoPlayer var3 = (IsoPlayer)var1.get(var2);
            float var4 = var3.getX() - var0.getX();
            float var5 = var3.getY() - var0.getY();
            if (var4 * var4 + var5 * var5 <= 2.25F) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static Vector2 applyRepulsion(IsoPlayer var0, Vector2 var1, IsoMovingObject var2, ArrayList<IsoPlayer> var3) {
      if (var3 != null && !var3.isEmpty() && var2 != null) {
         IsoPlayer var4 = null;
         float var5 = Float.MAX_VALUE;

         for (int var6 = 0; var6 < var3.size(); var6++) {
            IsoPlayer var7 = (IsoPlayer)var3.get(var6);
            float var8 = var7.getX() - var0.getX();
            float var9 = var7.getY() - var0.getY();
            float var10 = (float)Math.sqrt(var8 * var8 + var9 * var9);
            if (var10 < 1.0F && var10 < var5) {
               var4 = var7;
               var5 = var10;
            }
         }

         if (var4 == null) {
            return var1;
         } else {
            float var18 = var2.getX() - var0.getX();
            float var20 = var2.getY() - var0.getY();
            float var22 = (float)Math.sqrt(var18 * var18 + var20 * var20);
            if (var22 < 0.001F) {
               return var1;
            } else {
               var18 /= var22;
               var20 /= var22;
               float var23 = -var20;
               float var12 = -var18;
               float var13 = distToPoint(var0.getX() + var23, var0.getY() + var18, var4.getX(), var4.getY());
               float var14 = distToPoint(var0.getX() + var20, var0.getY() + var12, var4.getX(), var4.getY());
               float var15;
               float var16;
               if (var14 > var13) {
                  var15 = var1.x + var20;
                  var16 = var1.y + var12;
               } else {
                  var15 = var1.x + var23;
                  var16 = var1.y + var18;
               }

               float var17 = (float)Math.sqrt(var15 * var15 + var16 * var16);
               return var17 < 0.001F ? var1 : new Vector2(var15 / var17, var16 / var17);
            }
         }
      } else {
         return var1;
      }
   }

   public static float observedMeleeRange(IsoMovingObject var0) {
      if (var0 instanceof IsoPlayer) {
         InventoryItem var1 = ((IsoPlayer)var0).getPrimaryHandItem();
         if (var1 instanceof HandWeapon && !((HandWeapon)var1).isRanged()) {
            float var2 = ((HandWeapon)var1).getMaxRange();
            if (Float.isFinite(var2) && var2 > 0.0F) {
               return var2;
            }
         }
      }

      return 1.1F;
   }

   public static boolean canMeleeContact(IsoPlayer var0, IsoMovingObject var1, float var2) {
      return var0 != null
         && CombatTargetState.isCombatAttackable(var1)
         && Float.isFinite(var2)
         && var2 > 0.0F
         && Math.abs(var0.getZ() - var1.getZ()) < 0.5F
         && distance(var0, var1) <= var2
         && !NavGrid.hasFenceBetween(var0, var1)
         && NavPath.corridorWalkable(var0.getX(), var0.getY(), var1.getX(), var1.getY(), NavGrid.levelOf(var0));
   }

   public static float effectiveMeleeRange(IsoPlayer var0, HandWeapon var1) {
      if (var1 == null) {
         return 1.1F;
      } else {
         try {
            float var2 = var1.getMaxRange(var0) * var1.getRangeMod(var0);
            if (Float.isFinite(var2) && var2 > 0.0F) {
               return var2;
            }
         } catch (Throwable var3) {
         }

         float var4 = var1.getMaxRange();
         return Float.isFinite(var4) && var4 > 0.0F ? var4 : 1.1F;
      }
   }

   public static float reliableMeleeRange(float var0) {
      return Float.isFinite(var0) && !(var0 <= 0.0F) ? Math.max(var0 * 0.9F, var0 - 0.08F) : 1.0F;
   }

   private static float distToPoint(float var0, float var1, float var2, float var3) {
      float var4 = var0 - var2;
      float var5 = var1 - var3;
      return (float)Math.sqrt(var4 * var4 + var5 * var5);
   }
}
