package npcfw.debug;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatTactics;
import npcfw.ai.combat.RangedPositioning;
import npcfw.ai.combat.nodes.MeleeCombatNode;
import npcfw.core.IsoNPC;
import npcfw.utils.NPCMovementUtil;
import zombie.ai.AIBrainPlayerControlVars;
import zombie.ai.states.ZombieOnGroundState;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.iso.IsoMovingObject;

public final class CombatTracker {
   private static final String LOG_FILE = "NPCFW_combat_log.txt";
   private static final long HEARTBEAT_MS = 2000L;
   private static final boolean ENABLED = Boolean.getBoolean("npcfw.combatDebug");
   private static final CombatTracker DISABLED = new CombatTracker(null);
   private static final Map<String, CombatTracker> trackers = new ConcurrentHashMap<>();
   private static volatile boolean headerWritten = false;
   private static final Object WRITE_LOCK = new Object();
   private final String npcId;
   private String lastState = "";
   private boolean lastInCombat = false;
   private long lastHeartbeatMs = 0L;
   private String lastTacticalState = "";
   private long lastTacticalHeartbeatMs;

   private CombatTracker(String var1) {
      this.npcId = var1 != null && var1.length() >= 8 ? var1.substring(0, 8) : "unknown";
   }

   public static CombatTracker get(IsoPlayer var0) {
      if (!ENABLED) {
         return DISABLED;
      } else {
         String var1;
         if (var0 instanceof IsoNPC) {
            var1 = ((IsoNPC)var0).getNPCId();
         } else {
            var1 = "player-" + var0.playerIndex;
         }

         if (var1 == null) {
            var1 = String.valueOf(System.identityHashCode(var0));
         }

         return trackers.computeIfAbsent(var1, CombatTracker::new);
      }
   }

   public void sample(IsoPlayer var1, Blackboard var2) {
      if (ENABLED) {
         ensureHeader();
         boolean var3 = var2.getBool("inCombat", false);
         if (var3 && !this.lastInCombat) {
            write("[" + this.npcId + "] COMBAT ENTERED");
         } else if (!var3 && this.lastInCombat) {
            write("[" + this.npcId + "] COMBAT EXITED");
            this.lastState = "";
         }

         this.lastInCombat = var3;
         if (var3) {
            long var4 = System.currentTimeMillis();
            CombatTactics.Context var6 = CombatTactics.peek(var2);
            if (var6 != null) {
               String var7 = var6.phase
                  + "/"
                  + var6.objective
                  + "/"
                  + var6.searchMode
                  + "/"
                  + var6.action
                  + "/"
                  + var6.actionReason
                  + "/"
                  + var6.opportunity.result
                  + "/"
                  + var6.movementOwner
                  + "/"
                  + var6.fireReason
                  + "/"
                  + var6.position.stage
                  + "/"
                  + var6.position.reason;
               if (!var7.equals(this.lastTacticalState) || var4 - this.lastTacticalHeartbeatMs >= 2000L) {
                  CombatTactics.Contact var8 = var6.searchContact != null
                     ? var6.searchContact
                     : (var6.selected != null ? var6.selected : var6.position.contact);
                  write(
                     "["
                        + this.npcId
                        + "] TACTICS "
                        + var7
                        + " transition="
                        + var6.transitionReason
                        + " exposure="
                        + var6.opportunity.exposedThreat
                        + " source="
                        + (var8 != null ? var8.source : "none")
                        + " ageMs="
                        + (var8 != null ? var4 - var8.observedAt : 0L)
                        + " contacts="
                        + var6.contacts.size()
                        + " sightChecks="
                        + var6.visibilityChecks
                        + " gait="
                        + var6.locomotion.requested
                        + "/"
                        + var6.locomotion.effective
                        + " movementReason="
                        + var6.locomotion.reason
                        + " cover="
                        + RangedPositioning.describe(var6.position)
                  );
                  this.lastTacticalState = var7;
                  this.lastTacticalHeartbeatMs = var4;
               }
            }

            IsoMovingObject var43 = var2.getMovingObject("bestTarget");
            if (var43 != null) {
               float var44 = var1.getX();
               float var9 = var1.getY();
               float var10 = var43.getX();
               float var11 = var43.getY();
               float var12 = (float)Math.sqrt((var10 - var44) * (var10 - var44) + (var11 - var9) * (var11 - var9));
               boolean var13 = var1.isPerformingAttackAnimation();
               float var15 = 0.0F;
               float var16 = 0.0F;
               boolean var17 = false;

               boolean var14;
               try {
                  var14 = var1.CanAttack();
                  var15 = var1.getMeleeDelay();
                  var16 = var1.getRecoilDelay();
                  var17 = !var1.getHitInfoList().isEmpty();
               } catch (Exception var42) {
                  var14 = false;
               }

               boolean var18 = false;
               boolean var19 = false;

               try {
                  AIBrainPlayerControlVars var20 = NPCMovementUtil.getVars(var1);
                  if (var20 != null) {
                     var18 = var20.aiming;
                     var19 = var20.initiateAttack;
                  }
               } catch (Exception var41) {
               }

               boolean var45 = false;

               try {
                  var45 = var1.isAimAtFloor();
               } catch (Exception var40) {
               }

               boolean var21 = false;

               try {
                  var21 = var1.isPerformingShoveAnimation();
               } catch (Exception var39) {
               }

               int var22 = var2.getInt("enemyCount", 0);
               boolean var23 = isProne(var43);
               long var24 = var2.getLong("melee.aimStartedAt", 0L);
               long var26 = var24 > 0L ? Math.max(0L, var4 - var24) : 0L;
               boolean var28 = MeleeCombatNode.isAttackPending(var2, var4);
               boolean var29 = var2.getBool("melee.retreating", false);
               boolean var30 = var2.get("meleeApproach.path") != null;
               float var31 = var1.playerMoveDir.x;
               float var32 = var1.playerMoveDir.y;
               boolean var33 = var31 * var31 + var32 * var32 > 0.04F;
               String var34 = "stop";
               if (var33) {
                  float var35 = var10 - var44;
                  float var36 = var11 - var9;
                  float var37 = (float)Math.sqrt(var35 * var35 + var36 * var36);
                  if (var37 > 0.001F) {
                     float var38 = (var31 * var35 + var32 * var36) / var37;
                     if (var38 > 0.55F) {
                        var34 = "forward";
                     } else if (var38 < -0.55F) {
                        var34 = "back";
                     } else {
                        var34 = "strafe";
                     }
                  }
               }

               String var46;
               if (var21) {
                  var46 = "Shove";
               } else if (!var28 && (!var19 || var13)) {
                  if (var13) {
                     var46 = var45 ? "Stomp" : "Swing";
                  } else if (var24 > 0L) {
                     var46 = "AimUp";
                  } else if (var14 && !(var15 > 0.0F) && !(var16 > 0.0F)) {
                     if (var29) {
                        var46 = "Retreat";
                     } else if (!var30 && (var18 || !(var12 > 1.5F))) {
                        if (var18 && var12 > 1.3F && !var17) {
                           var46 = "CloseIn";
                        } else if (var33) {
                           if (var34.equals("back")) {
                              var46 = "Retreat";
                           } else if (var34.equals("strafe")) {
                              var46 = "Strafe";
                           } else {
                              var46 = "Advance";
                           }
                        } else {
                           var46 = "Hold";
                        }
                     } else {
                        var46 = "Approach";
                     }
                  } else {
                     var46 = "Cooldown" + (var33 ? "(" + var34 + ")" : "");
                  }
               } else {
                  var46 = "Swing";
               }

               if (!var46.equals(this.lastState)) {
                  write(
                     String.format(
                        "[%s] STATE %-14s dist=%.2f thr=%d aim=%s aimMs=%d pending=%s canAtk=%s mDelay=%.1f anim=%s",
                        this.npcId,
                        var46,
                        var12,
                        var22,
                        var18 ? "T" : "F",
                        var26,
                        var28 ? "T" : "F",
                        var14 ? "T" : "F",
                        var15,
                        var13 ? "T" : "F"
                     )
                  );
                  this.lastState = var46;
                  this.lastHeartbeatMs = var4;
               } else if (var4 - this.lastHeartbeatMs >= 2000L) {
                  float var47 = closestThreatDist(var1, var2);
                  write(
                     String.format(
                        "[%s] HEART %-14s dist=%.2f closeT=%.2f thr=%d move=%s prone=%s", this.npcId, var46, var12, var47, var22, var34, var23 ? "T" : "F"
                     )
                  );
                  this.lastHeartbeatMs = var4;
               }
            }
         }
      }
   }

   public void logEvent(String var1) {
      if (ENABLED) {
         ensureHeader();
         write("[" + this.npcId + "] EVENT " + var1);
      }
   }

   private static float closestThreatDist(IsoPlayer var0, Blackboard var1) {
      float var2 = Float.MAX_VALUE;
      ArrayList var3 = (ArrayList)var1.get("dangerousTargets");
      if (var3 != null) {
         float var4 = var0.getX();
         float var5 = var0.getY();

         for (int var6 = 0; var6 < var3.size(); var6++) {
            IsoZombie var7 = (IsoZombie)var3.get(var6);
            float var8 = var7.getX() - var4;
            float var9 = var7.getY() - var5;
            float var10 = (float)Math.sqrt(var8 * var8 + var9 * var9);
            if (var10 < var2) {
               var2 = var10;
            }
         }
      }

      return var2 == Float.MAX_VALUE ? -1.0F : var2;
   }

   private static boolean isProne(IsoMovingObject var0) {
      if (!(var0 instanceof IsoZombie)) {
         return false;
      } else {
         IsoZombie var1 = (IsoZombie)var0;

         try {
            if (var1.isKnockedDown()) {
               return true;
            }

            if (var1.isCurrentState(ZombieOnGroundState.instance())) {
               return true;
            }
         } catch (Exception var3) {
         }

         return false;
      }
   }

   private static void ensureHeader() {
      if (!headerWritten) {
         synchronized (WRITE_LOCK) {
            if (!headerWritten) {
               headerWritten = true;

               try (PrintWriter var1 = new PrintWriter(new FileWriter("NPCFW_combat_log.txt", false))) {
                  var1.println("=== NPCFW Combat Log ===");
                  var1.println("Started: " + new Date());
                  var1.println("Format: TT:TT.mmm [npcId] STATE name fields...");
                  var1.println("        TT:TT.mmm [npcId] HEART name (heartbeat every 2s)");
                  var1.println("        TT:TT.mmm [npcId] EVENT description");
                  var1.println("States: Idle Approach CloseIn AimUp Hold Advance Strafe Retreat");
                  var1.println("        Swing Cooldown(dir) Shove Stomp");
                  var1.println();
               } catch (Exception var7) {
               }
            }
         }
      }
   }

   private static void write(String var0) {
      synchronized (WRITE_LOCK) {
         try (PrintWriter var2 = new PrintWriter(new FileWriter("NPCFW_combat_log.txt", true))) {
            var2.println(timestamp() + " " + var0);
         } catch (Exception var8) {
         }
      }
   }

   private static String timestamp() {
      long var0 = System.currentTimeMillis();
      long var2 = var0 / 1000L;
      return String.format("%02d:%02d.%03d", var2 / 60L % 60L, var2 % 60L, var0 % 1000L);
   }
}
