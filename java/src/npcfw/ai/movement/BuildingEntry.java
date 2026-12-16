package npcfw.ai.movement;

import java.util.ArrayList;
import zombie.iso.BuildingDef;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoDoor;
import zombie.iso.objects.IsoWindow;

public final class BuildingEntry {
   private BuildingEntry() {
   }

   public static ArrayList<BuildingEntry.Entrance> findEntrances(BuildingDef var0, float var1, float var2, int var3) {
      ArrayList<Entrance> var4 = new ArrayList();
      if (var0 == null) {
         return var4;
      } else {
         int var5 = var0.getX();
         int var6 = var0.getY();
         int var7 = var0.getX2();
         int var8 = var0.getY2();

         for (int var9 = var6; var9 <= var8; var9++) {
            for (int var10 = var5; var10 <= var7; var10++) {
               IsoGridSquare var11 = IsoWorld.instance.currentCell.getGridSquare(var10, var9, var3);
               if (var11 != null) {
                  for (Object var13 : var11.getSpecialObjects()) {
                     if (var13 instanceof IsoDoor) {
                        IsoDoor var22 = (IsoDoor)var13;
                        IsoGridSquare var23 = var22.getOppositeSquare();
                        if (var23 != null && var11.isOutside() != var23.isOutside()) {
                           IsoGridSquare var24 = var11.isOutside() ? var11 : var23;
                           IsoGridSquare var25 = var11.isOutside() ? var23 : var11;
                           float var26 = var24.getX() - var1;
                           float var27 = var24.getY() - var2;
                           float var28 = (float)Math.sqrt(var26 * var26 + var27 * var27);
                           var4.add(new BuildingEntry.Entrance(var22, var24, var25, true, var28, !var22.isBarricaded()));
                        }
                     } else if (var13 instanceof IsoWindow) {
                        IsoWindow var14 = (IsoWindow)var13;
                        IsoGridSquare var15 = var14.getOppositeSquare();
                        if (var15 != null && var11.isOutside() != var15.isOutside()) {
                           IsoGridSquare var16 = var11.isOutside() ? var11 : var15;
                           IsoGridSquare var17 = var11.isOutside() ? var15 : var11;
                           float var18 = var16.getX() - var1;
                           float var19 = var16.getY() - var2;
                           float var20 = (float)Math.sqrt(var18 * var18 + var19 * var19);
                           boolean var21 = !var14.isBarricaded() && !var14.isSmashed();
                           var4.add(new BuildingEntry.Entrance(var14, var16, var17, false, var20, var21));
                        }
                     }
                  }
               }
            }
         }

         var4.sort((var0x, var1x) -> {
            if (var0x.usable != var1x.usable) {
               return var0x.usable ? -1 : 1;
            } else if (var0x.isDoor != var1x.isDoor) {
               return var0x.isDoor ? -1 : 1;
            } else {
               return Float.compare(var0x.distanceToNpc, var1x.distanceToNpc);
            }
         });
         return var4;
      }
   }

   public static BuildingDef getBuildingAt(float var0, float var1, int var2) {
      IsoGridSquare var3 = IsoWorld.instance.currentCell.getGridSquare((int)var0, (int)var1, var2);
      if (var3 != null && var3.getRoom() != null) {
         return var3.getRoom().building != null ? var3.getRoom().building.getDef() : null;
      } else {
         return null;
      }
   }

   public static class Entrance {
      public final IsoObject object;
      public final IsoGridSquare outsideSquare;
      public final IsoGridSquare insideSquare;
      public final boolean isDoor;
      public final float distanceToNpc;
      public final boolean usable;

      public Entrance(IsoObject var1, IsoGridSquare var2, IsoGridSquare var3, boolean var4, float var5, boolean var6) {
         this.object = var1;
         this.outsideSquare = var2;
         this.insideSquare = var3;
         this.isDoor = var4;
         this.distanceToNpc = var5;
         this.usable = var6;
      }
   }
}
