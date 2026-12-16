package npcfw.ui;

import java.lang.reflect.Method;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCPossession;
import npcfw.data.NPCData;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.vehicles.BaseVehicle;
import zombie.worldMap.UIWorldMap;
import zombie.worldMap.UIWorldMapV1;
import zombie.worldMap.WorldMapRenderer;

public final class NPCVanillaPresentation {
   private static volatile boolean characterNamesEnabled = true;
   private static Method renderPlayer;
   private static Method renderPlayerName;
   private static boolean mapMethodsResolved;
   private static boolean mapErrorLogged;

   private NPCVanillaPresentation() {
   }

   public static boolean setCharacterNamesEnabled(boolean var0) {
      characterNamesEnabled = var0;
      return var0;
   }

   public static boolean isRemoteForName(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         return isPartyAI(var0) ? characterNamesEnabled : var0.remote;
      }
   }

   public static boolean allowDisplayNameOption(boolean var0, IsoPlayer var1) {
      return isPartyAI(var1) ? characterNamesEnabled : var0;
   }

   public static boolean shouldForcePartyName(IsoGameCharacter var0) {
      if (characterNamesEnabled && isPartyAI(var0)) {
         IsoPlayer var1 = NPCPossession.getCursorControlledPlayer();
         if (var1 == null) {
            var1 = IsoPlayer.getInstance();
         }

         return var1 != null && (int)var0.getZ() == (int)var1.getZ() && var0.isOnScreen() && !var0.isInvisible();
      } else {
         return false;
      }
   }

   public static void renderNPCsOnMap(UIWorldMap var0) {
      if (var0 != null) {
         try {
            UIWorldMapV1 var1 = var0.getAPIv1();
            if (var1 == null) {
               return;
            }

            WorldMapRenderer var2 = var1.getRenderer();
            if (var2 == null || !var2.getBoolean("Players") || var2.getDisplayZoomF() >= 20.0F || !resolveMapMethods()) {
               return;
            }

            NPCManager var3 = NPCManager.getInstance();

            for (NPCData var5 : var3.getAllNPCData()) {
               if (var5 != null && !var5.isDead) {
                  IsoNPC var6 = var3.getNPC(var5.npcId);
                  if (var6 == null || !var6.isPossessed() && !var6.isDead()) {
                     float var7 = var5.posX;
                     float var8 = var5.posY;
                     String var9 = var5.displayName;
                     if (var6 != null) {
                        BaseVehicle var10 = var6.getVehicle();
                        var7 = var10 != null ? var10.getX() : var6.getX();
                        var8 = var10 != null ? var10.getY() : var6.getY();
                        if (var6.getUsername() != null && !var6.getUsername().isEmpty()) {
                           var9 = var6.getUsername();
                        }
                     }

                     if (Float.isFinite(var7) && Float.isFinite(var8)) {
                        renderPlayer.invoke(var0, var7, var8);
                        renderPlayerName.invoke(var0, var7, var8, var9);
                     }
                  }
               }
            }

            IsoPlayer var12 = NPCPossession.getOriginalPlayer();
            if (isPartyAI(var12) && !var12.isDead()) {
               BaseVehicle var13 = var12.getVehicle();
               float var14 = var13 != null ? var13.getX() : var12.getX();
               float var15 = var13 != null ? var13.getY() : var12.getY();
               renderPlayer.invoke(var0, var14, var15);
               renderPlayerName.invoke(var0, var14, var15, var12.getUsername());
            }
         } catch (Throwable var11) {
            logMapErrorOnce(var11);
         }
      }
   }

   private static boolean isPartyAI(IsoGameCharacter var0) {
      if (!(var0 instanceof IsoPlayer)) {
         return false;
      } else {
         IsoPlayer var1 = (IsoPlayer)var0;
         if (!var1.isDead() && !NPCPossession.isControlledCharacter(var1)) {
            return var1 instanceof IsoNPC ? NPCManager.isPlayerFactionMember((IsoNPC)var1) : NPCPossession.isAIControlledOriginal(var1);
         } else {
            return false;
         }
      }
   }

   private static synchronized boolean resolveMapMethods() {
      if (!mapMethodsResolved) {
         mapMethodsResolved = true;

         try {
            renderPlayer = UIWorldMap.class.getDeclaredMethod("renderPlayer", float.class, float.class);
            renderPlayerName = UIWorldMap.class.getDeclaredMethod("renderPlayerName", float.class, float.class, String.class);
            renderPlayer.setAccessible(true);
            renderPlayerName.setAccessible(true);
            return true;
         } catch (Throwable var1) {
            logMapErrorOnce(var1);
            return false;
         }
      } else {
         return renderPlayer != null && renderPlayerName != null;
      }
   }

   private static void logMapErrorOnce(Throwable var0) {
      if (!mapErrorLogged) {
         mapErrorLogged = true;
         System.out.println("[NPCFW] Vanilla NPC map presentation unavailable: " + var0.getClass().getSimpleName() + ": " + var0.getMessage());
      }
   }
}
