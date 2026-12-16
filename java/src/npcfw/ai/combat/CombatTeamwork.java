package npcfw.ai.combat;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import npcfw.ai.NPCFactionRelations;
import npcfw.ai.bt.Blackboard;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.debug.CombatReplayRecorder;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.core.Translator;
import zombie.iso.IsoMovingObject;

public final class CombatTeamwork {
   static final int MAX_ALLIES = 8;
   static final long INTERVAL = 250L;
   static final long REPORT_DELAY = 250L;
   static final long REPORT_COOLDOWN = 2000L;
   static final long LEASE = 1000L;
   static final float HEARING_RADIUS = 18.0F;
   private static int updates;
   private static long spent;

   static void beginFrame() {
      updates = 0;
      spent = 0L;
   }

   private CombatTeamwork() {
   }

   static boolean sameTeam(String var0, String var1, boolean var2) {
      return !var2 && var0 != null && var0.equals(var1) && !"NEUTRAL".equals(var0);
   }

   public static boolean allies(IsoPlayer var0, IsoPlayer var1) {
      return var0 != null
         && var1 != null
         && var0 != var1
         && !var0.isDead()
         && !var1.isDead()
         && var0.getCell() == var1.getCell()
         && sameTeam(NPCFactionRelations.factionIdFor(var0), NPCFactionRelations.factionIdFor(var1), NPCFactionRelations.isHostile(var0, var1));
   }

   private static CombatTeamwork.State peek(IsoPlayer var0) {
      CombatTactics.Context var1 = CombatTactics.peek(CombatTactics.blackboard(var0));
      return var1 == null ? null : var1.team;
   }

   static boolean eligible(IsoPlayer var0, Blackboard var1) {
      return CombatTactics.autonomous(var0)
         && var1 != null
         && !"passive".equals(CombatStance.effective(var0, var1))
         && (
            !(var0 instanceof IsoNPC)
               || !NPCManager.isBaseResident((IsoNPC)var0)
               || NPCManager.isActivePartyMember((IsoNPC)var0)
               || var1.getBool("inCombat", false)
               || var1.getMovingObject("bestTarget") != null
         );
   }

   public static void update(IsoPlayer var0, Blackboard var1, long var2) {
      CombatTactics.Context var4 = CombatTactics.peek(var1);
      if (!eligible(var0, var1)) {
         if (var4 != null) {
            var4.team.reset();
         }
      } else {
         if (var4 == null) {
            var4 = CombatTactics.get(var1);
         }

         CombatTeamwork.State var5 = var4.team;
         String var6 = NPCFactionRelations.factionIdFor(var0);
         if (var5.faction != null && !var5.faction.equals(var6)) {
            var5.reset();
         }

         var5.faction = var6;
         if (var5.nextUpdate == 0L) {
            var5.nextUpdate = var2 + Math.floorMod(stableId(var0).hashCode(), 250);
         }

         if (var2 >= var5.nextUpdate) {
            if (updates < 32 && spent < 1000000L) {
               updates++;
               long var7 = System.nanoTime();

               try {
                  var5.nextUpdate = var2 + 250L;
                  CombatObservations.teamNeighbors(var0, var5.allies);
                  var5.received.keySet().retainAll(var5.allies);
                  var5.visible.clear();
                  var5.supportTarget = null;
                  var5.supportingRecovery = false;

                  for (IsoPlayer var10 : var5.allies) {
                     CombatTeamwork.State var11 = peek(var10);
                     boolean var12 = TargetSelector.canObserve(var0, var1, var10);
                     if (var12) {
                        var5.visible.add(var10);
                     }

                     if (var11 != null && audible(var0, var10)) {
                        receive(var0, var1, var5, var10, var11, var2);
                     }

                     if (var12 && recovering(var10)) {
                        var5.supportingRecovery = true;

                        for (CombatTactics.Contact var14 : var4.contacts) {
                           if (var14.visible && var2 - var14.visualAt <= 500L && threatens(var14.target, var10)) {
                              var5.supportTarget = var14.target;
                              break;
                           }
                        }
                     }
                  }

                  if (var5.reserved != null && var4.position.chosen == var5.reserved && var4.position.stage != RangedPositioning.Stage.NONE) {
                     var5.leaseUntil = var2 + 1000L;
                  } else {
                     release(var1);
                  }

                  String var18 = var5.supportTarget != null
                     ? "support_recovering_ally"
                     : (var5.supportingRecovery ? "watch_while_ally_recovers" : (var5.allies.isEmpty() ? "solo" : "local_team"));
                  if (!var18.equals(var5.reason)) {
                     var5.reason = var18;
                     CombatReplayRecorder.teamwork(var0, null, var5.supportTarget, var18);
                  }
               } finally {
                  spent = spent + (System.nanoTime() - var7);
               }
            }
         }
      }
   }

   static boolean audible(IsoPlayer var0, IsoPlayer var1) {
      if (var0.getCurrentSquare() != null && var1.getCurrentSquare() != null) {
         float var2 = var0.getX() - var1.getX();
         float var3 = var0.getY() - var1.getY();
         float var4 = (var0.getZ() - var1.getZ()) * 3.0F;
         return HostileCharacterThreatAwareness.soundDelta(
               var2 * var2 + var3 * var3 + var4 * var4,
               18.0F,
               HostileCharacterThreatAwareness.humanHearingMultiplier(var0),
               var0.getCurrentSquare().getRoom() != var1.getCurrentSquare().getRoom(),
               var0.getCurrentSquare().isOutside() != var1.getCurrentSquare().isOutside()
            )
            < 1.0F;
      } else {
         return false;
      }
   }

   static boolean reportReady(long var0, long var2, long var4, long var6) {
      return var2 > var6 && var0 >= var2 + 250L && var4 <= var2 && var0 - var4 <= 3500L;
   }

   private static void receive(IsoPlayer var0, Blackboard var1, CombatTeamwork.State var2, IsoPlayer var3, CombatTeamwork.State var4, long var5) {
      ThreatAwareness.ContactReport var7 = var4.report;
      if (var7 != null
         && allies(var0, var3)
         && eligible(var3, CombatTactics.blackboard(var3))
         && NPCFactionRelations.factionIdFor(var3).equals(var4.faction)
         && reportReady(var5, var4.reportAt, var7.observedAt, var2.received.getOrDefault(var3, 0L))) {
         var2.received.put(var3, var4.reportAt);
         if (CombatTargetState.isCombatAttackable(var7.target)) {
            float var8 = (float)Math.hypot(var7.x - var0.getX(), var7.y - var0.getY());
            boolean var9 = ThreatAwareness.reportShared(var0, var1, var7, var8 + 2.0F, var5);
            if (var9) {
               var2.reportsReceived++;
            }

            CombatReplayRecorder.teamwork(var0, var3, var7.target, var9 ? "report_received" : "report_kept_local_evidence");
         }
      }
   }

   public static void report(IsoPlayer var0, Blackboard var1, IsoMovingObject var2, long var3) {
      CombatTactics.Context var5 = CombatTactics.peek(var1);
      if (var5 != null && eligible(var0, var1)) {
         CombatTeamwork.State var6 = var5.team;
         if (!var6.allies.isEmpty() && var3 >= var6.nextReport) {
            CombatTactics.Contact var7 = var5.contact(var2);
            if (var7 != null && var7.confirmed && var7.visible && "seen".equals(var7.source) && var3 - var7.visualAt <= 500L) {
               var6.report = ThreatAwareness.reportOf(var1, var2);
               var6.reportAt = var3;
               var6.nextReport = var3 + 2000L;
               var6.reportsSent++;
               CombatReplayRecorder.teamwork(var0, null, var2, "report_sent");
               if (var0 instanceof IsoNPC) {
                  GibberishBridge.emit((IsoNPC)var0, "Danger|" + Translator.getText("IGUI_NPCFW_TeamContact"), null, var2, 1, "");
               }
            }
         }
      }
   }

   static boolean recovering(IsoPlayer var0) {
      return var0.getVariableBoolean("isLoading")
         || var0.getVariableBoolean("isRacking")
         || var0.getVariableBoolean("isUnloading")
         || var0.isOnFloor()
         || var0.isKnockedDown()
         || "Bandage".equalsIgnoreCase(var0.getVariableString("PerformingAction"));
   }

   private static boolean threatens(IsoMovingObject var0, IsoPlayer var1) {
      return var0 instanceof IsoZombie
         ? ((IsoZombie)var0).getTarget() == var1
         : var0 instanceof IsoPlayer && ((IsoPlayer)var0).isAiming() && ((IsoPlayer)var0).getDotWithForwardDirection(var1.getX(), var1.getY()) >= 0.85F;
   }

   static IsoPlayer threatenedAlly(IsoPlayer var0, Blackboard var1, IsoMovingObject var2) {
      CombatTactics.Context var3 = CombatTactics.peek(var1);
      if (var3 == null) {
         return null;
      } else {
         for (IsoPlayer var5 : var3.team.visible) {
            if (allies(var0, var5) && threatens(var2, var5)) {
               return var5;
            }
         }

         return null;
      }
   }

   static double supportBonus(Blackboard var0, IsoMovingObject var1) {
      CombatTactics.Context var2 = CombatTactics.peek(var0);
      return var2 != null && var2.team.supportTarget == var1 ? 8.0 : 0.0;
   }

   public static void reserve(IsoPlayer var0, Blackboard var1, RangedPositioning.Candidate var2, long var3) {
      if (var2 != null && eligible(var0, var1)) {
         CombatTeamwork.State var5 = CombatTactics.get(var1).team;
         if (var5.reserved != var2) {
            var5.reservedAt = var3;
         }

         if (var5.reserved != var2) {
            CombatReplayRecorder.teamwork(var0, null, null, "position_reserved");
         }

         var5.reserved = var2;
         var5.reservedZ = var0.getZ();
         var5.leaseUntil = var3 + 1000L;
         var5.faction = NPCFactionRelations.factionIdFor(var0);
      }
   }

   public static void release(Blackboard var0) {
      CombatTactics.Context var1 = CombatTactics.peek(var0);
      if (var1 != null) {
         var1.team.reserved = null;
         var1.team.leaseUntil = 0L;
      }
   }

   static boolean reservationValid(long var0, long var2, boolean var4, boolean var5) {
      return var4 && var5 && var0 < var2;
   }

   static float overlap(float var0, float var1, float var2, float var3) {
      return Math.max(0.0F, 1.0F - (float)Math.hypot(var0 - var2, var1 - var3) / 1.2F);
   }

   static float lanePenalty(float var0, float var1, float var2, float var3, float var4, float var5) {
      float var6 = var4 - var2;
      float var7 = var5 - var3;
      float var8 = var6 * var6 + var7 * var7;
      if (var8 < 0.01F) {
         return 0.0F;
      } else {
         float var9 = ((var0 - var2) * var6 + (var1 - var3) * var7) / var8;
         return !(var9 <= 0.0F) && !(var9 >= 1.0F)
            ? 16.0F * Math.max(0.0F, 1.0F - (float)Math.hypot(var0 - var2 - var9 * var6, var1 - var3 - var9 * var7) / 0.8F)
            : 0.0F;
      }
   }

   static String stableId(IsoPlayer var0) {
      return var0 instanceof IsoNPC && ((IsoNPC)var0).getNPCData() != null ? ((IsoNPC)var0).getNPCData().npcId : "player:" + var0.getOnlineID();
   }

   public static float positionAdjustment(IsoPlayer var0, Blackboard var1, RangedPositioning.Candidate var2, CombatTactics.Contact var3, long var4) {
      CombatTactics.Context var6 = CombatTactics.peek(var1);
      if (var6 == null) {
         return 0.0F;
      } else {
         CombatTeamwork.State var7 = var6.team;
         float var8 = 0.0F;

         for (IsoPlayer var10 : var7.allies) {
            if (allies(var0, var10) && !(Math.abs(var10.getZ() - var0.getZ()) > 0.5F)) {
               boolean var11 = var7.visible.contains(var10);
               if (var11) {
                  var8 += 30.0F * overlap(var2.x, var2.y, var10.getX(), var10.getY());
               }

               CombatTeamwork.State var12 = peek(var10);
               if (var12 != null
                  && reservationValid(
                     var4, var12.leaseUntil, eligible(var10, CombatTactics.blackboard(var10)), NPCFactionRelations.factionIdFor(var10).equals(var12.faction)
                  )
                  && var12.reserved != null
                  && Math.abs(var12.reservedZ - var0.getZ()) < 0.5F
                  && (var11 || audible(var0, var10))) {
                  RangedPositioning.Candidate var13 = var12.reserved;
                  float var14 = Math.max(overlap(var2.x, var2.y, var13.x, var13.y), overlap(var2.fireX, var2.fireY, var13.fireX, var13.fireY));
                  boolean var15 = var12.reservedAt + 250L < var4;
                  var8 += var14 * (!var15 && stableId(var10).compareTo(stableId(var0)) >= 0 ? 20.0F : 45.0F);
               }

               if (var11 && var10.isAiming() && var3 != null && var10.getDotWithForwardDirection(var3.x, var3.y) > 0.85F) {
                  var8 += lanePenalty(var2.fireX, var2.fireY, var10.getX(), var10.getY(), var3.x, var3.y);
               }
            }
         }

         if (var8 > 0.0F) {
            var7.reservationConflicts++;
         }

         float var16 = var7.supportingRecovery && !var2.shelterOnly
            ? 8.0F * Math.max(0.0F, 1.0F - (float)Math.hypot(var2.x - var0.getX(), var2.y - var0.getY()) / 2.0F)
            : 0.0F;
         return var16 - Math.min(80.0F, var8);
      }
   }

   public static final class State {
      final ArrayList<IsoPlayer> allies = new ArrayList<>(8);
      final ArrayList<IsoPlayer> visible = new ArrayList<>(8);
      final IdentityHashMap<IsoPlayer, Long> received = new IdentityHashMap<>();
      ThreatAwareness.ContactReport report;
      String faction;
      long nextUpdate;
      long reportAt;
      long nextReport;
      long leaseUntil;
      long reservedAt;
      RangedPositioning.Candidate reserved;
      float reservedZ;
      IsoMovingObject supportTarget;
      boolean supportingRecovery;
      public String reason = "idle";
      public int reportsSent;
      public int reportsReceived;
      public int reservationConflicts;

      public void reset() {
         this.allies.clear();
         this.visible.clear();
         this.received.clear();
         this.report = null;
         this.reserved = null;
         this.supportTarget = null;
         this.supportingRecovery = false;
         this.faction = null;
         this.nextUpdate = this.reportAt = this.nextReport = this.leaseUntil = this.reservedAt = 0L;
         this.reason = "idle";
      }
   }
}
