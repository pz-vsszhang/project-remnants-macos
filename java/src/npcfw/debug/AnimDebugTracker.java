package npcfw.debug;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.concurrent.ConcurrentHashMap;
import npcfw.utils.NPCMovementUtil;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.characters.IsoPlayer;

public class AnimDebugTracker {
   private static final ConcurrentHashMap<IsoPlayer, AnimDebugTracker> trackers = new ConcurrentHashMap<>();
   private static long globalFrame = 0L;
   private final IsoPlayer player;
   private final String filename;
   private PrintWriter writer;
   private boolean headerWritten = false;

   public static void tickGlobalFrame() {
      globalFrame++;
   }

   public static AnimDebugTracker get(IsoPlayer var0) {
      return trackers.computeIfAbsent(var0, var0x -> new AnimDebugTracker(var0x));
   }

   public static void remove(IsoPlayer var0) {
      AnimDebugTracker var1 = trackers.remove(var0);
      if (var1 != null) {
         var1.close();
      }
   }

   private AnimDebugTracker(IsoPlayer var1) {
      this.player = var1;
      String var2 = var1.getUsername() != null ? var1.getUsername().replaceAll("[^a-zA-Z0-9]", "_") : "unknown";
      this.filename = "NPCFW_animdebug_" + var2 + ".csv";

      try {
         this.writer = new PrintWriter(new FileWriter(this.filename, false));
      } catch (Exception var4) {
         System.out.println("[NPCFW] AnimDebug: failed to open " + this.filename);
      }
   }

   public void sample() {
      if (this.writer != null) {
         if (!this.headerWritten) {
            this.writer
               .println(
                  "frame,fwdDirX,fwdDirY,dirAngle,renderedAngle,pmDirX,pmDirY,strafeX,strafeY,varsMelee,varsInitAtk,varsJustMoved,varsAiming,isAiming,isAttackAnim,isShoveAnim,isJustMoved,attackStarted,doShove,currentSpeed,posX,posY,animAngle,animState"
               );
            this.headerWritten = true;
         }

         try {
            float var1 = this.player.getForwardDirection().x;
            float var2 = this.player.getForwardDirection().y;
            float var3 = this.player.getDirectionAngle();
            float var4 = 0.0F;

            try {
               var4 = this.player.legsSprite.modelSlot.model.animPlayer.getRenderedAngle();
            } catch (Exception var29) {
            }

            float var5 = this.player.playerMoveDir.x;
            float var6 = this.player.playerMoveDir.y;
            float var7 = 0.0F;
            float var8 = 0.0F;
            boolean var9 = false;
            boolean var10 = false;
            boolean var11 = false;
            boolean var12 = false;
            AIBrainPlayerControlVars var13 = NPCMovementUtil.getVars(this.player);
            if (var13 != null) {
               var7 = var13.strafeX;
               var8 = var13.strafeY;
               var9 = var13.melee;
               var10 = var13.initiateAttack;
               var11 = var13.justMoved;
               var12 = var13.aiming;
            }

            boolean var14 = this.player.isAiming();
            boolean var15 = this.player.isPerformingAttackAnimation();
            boolean var16 = this.player.isPerformingShoveAnimation();
            boolean var17 = this.player.isJustMoved();
            boolean var18 = this.player.isAttackStarted();
            boolean var19 = this.player.isDoShove();
            String var20 = "";

            try {
               var20 = this.player.getCurrentStateName();
            } catch (Exception var28) {
            }

            float var21 = 0.0F;

            try {
               var21 = this.player.currentSpeed;
            } catch (Exception var27) {
            }

            float var22 = this.player.getX();
            float var23 = this.player.getY();
            float var24 = 0.0F;

            try {
               var24 = this.player.getAnimationPlayer().getAngle();
            } catch (Exception var26) {
            }

            this.writer
               .printf(
                  "%d,%.3f,%.3f,%.1f,%.1f,%.3f,%.3f,%.3f,%.3f,%b,%b,%b,%b,%b,%b,%b,%b,%b,%b,%.3f,%.3f,%.3f,%.3f,%s%n",
                  globalFrame,
                  var1,
                  var2,
                  var3,
                  var4,
                  var5,
                  var6,
                  var7,
                  var8,
                  var9,
                  var10,
                  var11,
                  var12,
                  var14,
                  var15,
                  var16,
                  var17,
                  var18,
                  var19,
                  var21,
                  var22,
                  var23,
                  var24,
                  var20
               );
            this.writer.flush();
         } catch (Exception var30) {
         }
      }
   }

   public void close() {
      if (this.writer != null) {
         this.writer.close();
         this.writer = null;
      }
   }
}
