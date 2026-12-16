package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Comparator;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatTargetState;
import npcfw.ai.combat.ThreatAwareness;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import zombie.iso.IsoMovingObject;

public final class SafehouseThreatAlert {
   private static final float PERIMETER_RANGE = 12.0F;
   private static final float VERTICAL_TILE_COST = 3.0F;
   private static final long ALERT_COOLDOWN_MS = 12000L;
   private static final int MAX_RESPONDERS = 2;
   private static volatile float hearingRadius = 18.0F;
   private static long nextAlertAt;
   private static boolean lastAlertInside;

   private SafehouseThreatAlert() {
   }

   public static void setHearingRadius(double var0) {
      hearingRadius = (float)Math.max(0.0, Math.min(50.0, var0));
   }

   public static void reset() {
      nextAlertAt = 0L;
      lastAlertInside = false;
   }

   public static boolean withinHearingRange(float var0, float var1, float var2, float var3) {
      if (var3 <= 0.0F) {
         return false;
      } else {
         float var4 = var2 * 3.0F;
         return var0 * var0 + var1 * var1 + var4 * var4 <= var3 * var3;
      }
   }

   public static void report(IsoNPC var0, IsoMovingObject var1, int var2) {
      try {
         reportSafely(var0, var1, var2);
      } catch (Throwable var4) {
      }
   }

   private static void reportSafely(IsoNPC var0, IsoMovingObject var1, int var2) {
      float var3 = hearingRadius;
      if (!(var3 <= 0.0F) && var0 != null && !var0.isDead() && NPCManager.isBaseResident(var0) && CombatTargetState.isCombatAttackable(var1)) {
         FactionBase var4 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var4 != null) {
            ThreatAwareness.ContactReport var5 = ThreatAwareness.reportOf(var0.getBlackboard(), var1);
            if (var5 != null) {
               float var6 = distanceSqToBase(var4, var5.x, var5.y, var5.z);
               if (!(var6 > 144.0F)) {
                  boolean var7 = var6 <= 0.001F;
                  long var8 = System.currentTimeMillis();
                  if (var8 >= nextAlertAt || var7 && !lastAlertInside) {
                     int var10 = 0;
                     ArrayList<SafehouseThreatAlert.Responder> var11 = new ArrayList();

                     for (IsoNPC var13 : NPCManager.getInstance().getPhasedInNPCs()) {
                        if (var13 != null
                           && var13 != var0
                           && !var13.isDead()
                           && NPCManager.isBaseResident(var13)
                           && SafehouseManager.getInstance().getBaseForNPC(var13) == var4
                           && withinHearingRange(var13.getX() - var0.getX(), var13.getY() - var0.getY(), var13.getZ() - var0.getZ(), var3)) {
                           var10++;
                           Blackboard var14 = var13.getBlackboard();
                           if (var14 != null && !var14.has("bestTarget") && !var14.getBool("inCombat", false)) {
                              SafehouseJob var15 = SafehouseJob.fromString(var13.getNPCData() != null ? var13.getNPCData().safehouseJob : null);
                              int var16 = responderPriority(var7, var15, var13.isAsleep());
                              if (var16 >= 0) {
                                 float var17 = var5.x - var13.getX();
                                 float var18 = var5.y - var13.getY();
                                 float var19 = (var5.z - var13.getZ()) * 3.0F;
                                 float var20 = var17 * var17 + var18 * var18 + var19 * var19;
                                 var11.add(new SafehouseThreatAlert.Responder(var13, var14, var16, var20));
                              }
                           }
                        }
                     }

                     if (var10 != 0) {
                        var11.sort(
                           Comparator.<SafehouseThreatAlert.Responder>comparingInt(var0x -> var0x.priority).thenComparingDouble(var0x -> var0x.distanceSq)
                        );
                        boolean var21 = !var11.isEmpty() && ((SafehouseThreatAlert.Responder)var11.get(0)).priority < 2;
                        int var22 = var21 ? 2 : 1;
                        int var23 = 0;

                        for (SafehouseThreatAlert.Responder var25 : var11) {
                           if (var23 >= var22 || var21 && var25.priority >= 2) {
                              break;
                           }

                           float var26 = (float)Math.sqrt(var25.distanceSq) + 2.0F;
                           if (ThreatAwareness.reportShared(var25.listener, var25.blackboard, var5, var26, var8)) {
                              var23++;
                           }
                        }

                        nextAlertAt = var8 + 12000L;
                        lastAlertInside = var7;
                        GibberishBridge.emit(
                           var0,
                           var7 ? "Danger|Threat entered the safehouse" : "Safehouse|Safehouse perimeter appears unsafe",
                           null,
                           var1,
                           Math.max(1, var2),
                           ""
                        );
                     }
                  }
               }
            }
         }
      }
   }

   static int responderPriority(boolean var0, SafehouseJob var1, boolean var2) {
      SafehouseJob var3 = var1 != null ? var1 : SafehouseJob.NONE;
      if (var0 || var3 == SafehouseJob.GUARD && !var2) {
         int var4 = var3 == SafehouseJob.GUARD ? 0 : (var3 == SafehouseJob.NONE ? 1 : 2);
         return var2 ? var4 + 2 : var4;
      } else {
         return -1;
      }
   }

   private static float distanceSqToBase(FactionBase var0, float var1, float var2, float var3) {
      float var4 = Float.POSITIVE_INFINITY;
      if (var0.areas.isEmpty()) {
         var4 = distanceSqToRectangle(var1, var2, var0.minX, var0.minY, var0.maxX, var0.maxY);
      } else {
         for (FactionBase.Area var6 : var0.areas) {
            if (var6 != null) {
               var4 = Math.min(var4, distanceSqToRectangle(var1, var2, var6.minX, var6.minY, var6.maxX, var6.maxY));
            }
         }
      }

      float var7 = var3 < var0.minZ ? var0.minZ - var3 : (var3 > var0.maxZ ? var3 - var0.maxZ : 0.0F);
      var7 *= 3.0F;
      return var4 + var7 * var7;
   }

   private static float distanceSqToRectangle(float var0, float var1, int var2, int var3, int var4, int var5) {
      float var6 = var0 < var2 ? var2 - var0 : (var0 > var4 ? var0 - var4 : 0.0F);
      float var7 = var1 < var3 ? var3 - var1 : (var1 > var5 ? var1 - var5 : 0.0F);
      return var6 * var6 + var7 * var7;
   }

   private static final class Responder {
      private final IsoNPC listener;
      private final Blackboard blackboard;
      private final int priority;
      private final float distanceSq;

      private Responder(IsoNPC var1, Blackboard var2, int var3, float var4) {
         this.listener = var1;
         this.blackboard = var2;
         this.priority = var3;
         this.distanceSq = var4;
      }
   }
}
