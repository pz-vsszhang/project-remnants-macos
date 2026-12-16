package npcfw.ai;

import java.util.ArrayList;
import npcfw.ai.bt.Blackboard;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoCell;
import zombie.iso.IsoMovingObject;

public class NPCSensorScan {
   private static final float FRIENDLY_RADIUS = 3.0F;

   public static void scanFriendlies(IsoPlayer var0, Blackboard var1) {
      float var2 = var0.getX();
      float var3 = var0.getY();
      float var4 = 9.0F;
      IsoCell var5 = var0.getCell();
      if (var5 == null) {
         var1.set("nearbyFriendlies", new ArrayList());
      } else {
         ArrayList var6 = new ArrayList();

         for (IsoMovingObject var8 : var5.getObjectList()) {
            if (var8 instanceof IsoPlayer && var8 != var0) {
               IsoPlayer var9 = (IsoPlayer)var8;
               if (var9.isAlive() && NPCFactionRelations.isProtectedNonHostile(var0, var9)) {
                  float var10 = var2 - var9.getX();
                  float var11 = var3 - var9.getY();
                  float var12 = var10 * var10 + var11 * var11;
                  if (!(var12 > var4)) {
                     var6.add(var9);
                  }
               }
            }
         }

         var1.set("nearbyFriendlies", var6);
      }
   }
}
