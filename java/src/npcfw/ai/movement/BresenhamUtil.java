package npcfw.ai.movement;

import java.util.ArrayList;
import zombie.core.properties.PropertyContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.iso.SpriteDetails.IsoFlagType;

public final class BresenhamUtil {
   private BresenhamUtil() {
   }

   public static ArrayList<IsoObject> findHoppablesOnLine(int var0, int var1, int var2, int var3, int var4) {
      ArrayList var5 = new ArrayList();
      int var6 = Math.abs(var2 - var0);
      int var7 = Math.abs(var3 - var1);
      int var8 = var0 < var2 ? 1 : -1;
      int var9 = var1 < var3 ? 1 : -1;
      int var10 = var6 - var7;
      int var11 = var0;
      int var12 = var1;
      int var13 = var6 + var7 + 2;

      for (int var14 = 0; var14 < var13; var14++) {
         IsoGridSquare var15 = IsoWorld.instance.currentCell.getGridSquare(var11, var12, var4);
         if (var15 != null) {
            for (Object var17 : var15.getSpecialObjects()) {
               if (var17 instanceof IsoObject) {
                  IsoObject var18 = (IsoObject)var17;
                  PropertyContainer var19 = var18.getProperties();
                  if (var19 != null && (var19.has(IsoFlagType.HoppableN) || var19.has(IsoFlagType.HoppableW)) && !var5.contains(var18)) {
                     var5.add(var18);
                  }
               }
            }
         }

         if (var11 == var2 && var12 == var3) {
            break;
         }

         int var20 = var10 * 2;
         if (var20 > -var7) {
            var10 -= var7;
            var11 += var8;
         }

         if (var20 < var6) {
            var10 += var6;
            var12 += var9;
         }
      }

      return var5;
   }
}
