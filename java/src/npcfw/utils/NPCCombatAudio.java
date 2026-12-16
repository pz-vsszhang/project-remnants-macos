package npcfw.utils;

import fmod.fmod.FMODManager;
import zombie.audio.BaseSoundEmitter;
import zombie.audio.parameters.ParameterFirearmDistance;
import zombie.audio.parameters.ParameterFirearmInside;
import zombie.audio.parameters.ParameterFirearmRoomSize;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoWorld;

public final class NPCCombatAudio {
   private NPCCombatAudio() {
   }

   public static long playAt(IsoGameCharacter var0, String var1) {
      return playAt(var0, var1, false, false);
   }

   public static long playFirearmAt(IsoPlayer var0, String var1) {
      return playAt(var0, var1, true, false);
   }

   public static long playMeleeImpactAt(IsoGameCharacter var0, String var1) {
      return playAt(var0, var1, false, true);
   }

   private static long playAt(IsoGameCharacter var0, String var1, boolean var2, boolean var3) {
      if (var0 != null && var1 != null && !var1.trim().isEmpty() && IsoWorld.instance != null) {
         try {
            BaseSoundEmitter var4 = IsoWorld.instance.getFreeEmitter(var0.getX(), var0.getY(), var0.getZ());
            var4.setPlayRemoteEvents(var0 instanceof IsoPlayer && !((IsoPlayer)var0).isLocalPlayer());
            long var5 = var4.playSound(var1);
            if (var5 == 0L) {
               return 0L;
            } else {
               if (var2 && var0 instanceof IsoPlayer) {
                  applyFirearmParameters(var4, var5, (IsoPlayer)var0);
               }

               if (var3) {
                  applyMeleeImpactParameters(var4, var5);
               }

               var4.tick();
               return var5;
            }
         } catch (Throwable var7) {
            System.err.println("[NPCFW] Failed to play combat sound '" + var1 + "': " + var7.getClass().getSimpleName());
            return 0L;
         }
      } else {
         return 0L;
      }
   }

   private static void applyFirearmParameters(BaseSoundEmitter var0, long var1, IsoPlayer var3) {
      try {
         var0.setParameterValue(var1, FMODManager.instance.getParameterDescription("FirearmInside"), new ParameterFirearmInside(var3).calculateCurrentValue());
         var0.setParameterValue(
            var1, FMODManager.instance.getParameterDescription("FirearmRoomSize"), new ParameterFirearmRoomSize(var3).calculateCurrentValue()
         );
         var0.setParameterValue(
            var1, FMODManager.instance.getParameterDescription("FirearmDistance"), new ParameterFirearmDistance(var3).calculateCurrentValue()
         );
         var0.setParameterValue(var1, FMODManager.instance.getParameterDescription("LocalPlayer"), 0.0F);
      } catch (Throwable var5) {
      }
   }

   private static void applyMeleeImpactParameters(BaseSoundEmitter var0, long var1) {
      try {
         var0.setParameterValue(var1, FMODManager.instance.getParameterDescription("MeleeHitSurface"), 1.0F);
      } catch (Throwable var4) {
      }
   }
}
