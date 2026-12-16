package npcfw.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import npcfw.ai.bt.Blackboard;
import npcfw.conversation.NPCDirectOrderController;
import npcfw.nav.NavGrid;
import npcfw.nav.NavMover;
import npcfw.utils.NPCMovementUtil;
import org.joml.Vector3f;
import zombie.characters.CharacterStat;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoCell;
import zombie.iso.IsoDirections;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.seating.SeatingManager;

public final class PartyBreakController {
   public static final String STATUS_NO_REST_SPOT = "no_rest_spot";
   private static final String NAV_PREFIX = "partyBreak.nav";
   private static final float ZONE_RADIUS = 6.0F;
   private static final float ARRIVAL_DISTANCE = 0.28F;
   private static final long MOVE_TIMEOUT_MS = 20000L;
   private static final long SIT_TIMEOUT_MS = 5000L;
   private static final long SIT_RETRY_MS = 700L;
   private static final long GET_UP_TIMEOUT_MS = 3000L;
   private static final long MIN_BREAK_MS = 15000L;
   private static final long MAX_BREAK_MS = 180000L;
   private static final float RESTED_ENDURANCE = 0.995F;
   private static final Map<IsoPlayer, PartyBreakController.Session> SESSIONS = new IdentityHashMap<>();
   private static final Map<IsoObject, IsoPlayer> SEAT_RESERVATIONS = new IdentityHashMap<>();
   private static final Map<IsoGridSquare, IsoPlayer> GROUND_RESERVATIONS = new IdentityHashMap<>();

   private PartyBreakController() {
   }

   public static synchronized String begin(IsoPlayer var0, IsoPlayer var1) {
      if (!isLiving(var0) || !isLiving(var1) || var1.getSquare() == null) {
         return "invalid";
      } else if (SESSIONS.containsKey(var0)) {
         return "busy";
      } else {
         PartyBreakController.Session var2 = new PartyBreakController.Session(var1, PartyBreakController.BreakZone.around(var1));
         if (!chooseSpot(var0, var2)) {
            return "no_rest_spot";
         } else {
            SESSIONS.put(var0, var2);
            setTask(var0);
            return "accepted";
         }
      }
   }

   public static synchronized boolean tick(IsoPlayer var0, boolean var1) {
      PartyBreakController.Session var2 = SESSIONS.get(var0);
      if (var2 == null) {
         return false;
      } else if (!isLiving(var0) || var1) {
         finish(var0, var2, true);
         return false;
      } else if (isSeated(var0) && outsideLivePartyZone(var0, var2)) {
         finish(var0, var2, true);
         return false;
      } else {
         long var3 = System.currentTimeMillis();
         if (var2.phase == PartyBreakController.Phase.MOVING) {
            return tickMoving(var0, var2, var3);
         } else if (var2.phase == PartyBreakController.Phase.TURNING) {
            return tickTurning(var0, var2, var3);
         } else if (var2.phase == PartyBreakController.Phase.SITTING) {
            return tickSitting(var0, var2, var3);
         } else if (var2.phase == PartyBreakController.Phase.RESTING) {
            return tickResting(var0, var2, var3);
         } else if (var2.phase == PartyBreakController.Phase.EXITING) {
            return tickExiting(var0, var2, var3);
         } else {
            finish(var0, var2, true);
            return false;
         }
      }
   }

   public static synchronized void cancel(IsoPlayer var0, boolean var1) {
      PartyBreakController.Session var2 = SESSIONS.get(var0);
      if (var2 != null) {
         finish(var0, var2, var1);
      }
   }

   public static synchronized boolean isActive(IsoPlayer var0) {
      return var0 != null && SESSIONS.containsKey(var0);
   }

   public static synchronized void reset() {
      for (Entry var1 : new IdentityHashMap<>(SESSIONS).entrySet()) {
         finish((IsoPlayer)var1.getKey(), (PartyBreakController.Session)var1.getValue(), true);
      }

      SESSIONS.clear();
      SEAT_RESERVATIONS.clear();
      GROUND_RESERVATIONS.clear();
   }

   private static boolean tickMoving(IsoPlayer var0, PartyBreakController.Session var1, long var2) {
      if (!validSpot(var0, var1)) {
         return retryAnotherSpot(var0, var1, var2);
      } else if (distanceSq(var0, var1.spot.x, var1.spot.y) <= 0.0784F && NavGrid.levelOf(var0) == var1.spot.z) {
         NavMover.clear(var1.navigation, "partyBreak.nav");
         NPCMovementUtil.stopMovement(var0, true);
         var1.phase = PartyBreakController.Phase.TURNING;
         var1.phaseStartedAtMs = var2;
         return true;
      } else if (var2 - var1.phaseStartedAtMs >= 20000L) {
         return retryAnotherSpot(var0, var1, var2);
      } else {
         NavMover.moveToward(var0, var1.navigation, "partyBreak.nav", var1.spot.x, var1.spot.y, var1.spot.z, false);
         setTask(var0);
         return true;
      }
   }

   private static boolean tickTurning(IsoPlayer var0, PartyBreakController.Session var1, long var2) {
      NPCMovementUtil.stopMovement(var0, true);
      PartyBreakController.BreakSpot var4 = var1.spot;
      if (var4 == null) {
         return retryAnotherSpot(var0, var1, var2);
      } else {
         if (var4.seat != null) {
            if (!prepareSeat(var0, var4)) {
               return retryAnotherSpot(var0, var1, var2);
            }

            if (var0.shouldBeTurning() && var2 - var1.phaseStartedAtMs < 1200L) {
               return true;
            }
         }

         requestSit(var0, var4);
         var1.lastSitRequestAtMs = var2;
         var1.phase = PartyBreakController.Phase.SITTING;
         var1.phaseStartedAtMs = var2;
         setTask(var0);
         return true;
      }
   }

   private static boolean tickSitting(IsoPlayer var0, PartyBreakController.Session var1, long var2) {
      NPCMovementUtil.stopMovement(var0, true);
      if (isSeatedAt(var0, var1.spot)) {
         var0.setIsResting(true);
         var1.phase = PartyBreakController.Phase.RESTING;
         var1.phaseStartedAtMs = var2;
         setTask(var0);
         return true;
      } else if (var2 - var1.phaseStartedAtMs >= 5000L) {
         return retryAnotherSpot(var0, var1, var2);
      } else {
         if (var2 - var1.lastSitRequestAtMs >= 700L && (var1.spot.seat != null || !groundSitTransitionActive(var0))) {
            requestSit(var0, var1.spot);
            var1.lastSitRequestAtMs = var2;
         }

         return true;
      }
   }

   private static boolean tickResting(IsoPlayer var0, PartyBreakController.Session var1, long var2) {
      NPCMovementUtil.stopMovement(var0, true);
      if (!isSeatedAt(var0, var1.spot)) {
         return retryAnotherSpot(var0, var1, var2);
      } else {
         var0.setIsResting(true);
         setTask(var0);
         long var4 = var2 - var1.phaseStartedAtMs;
         if (var4 < 180000L && (var4 < 15000L || !(endurance(var0) >= 0.995F))) {
            return true;
         } else {
            NPCDirectOrderController.partyActivityFinished(var0, "BREAK", true, 0);
            finish(var0, var1, true);
            return false;
         }
      }
   }

   private static boolean retryAnotherSpot(IsoPlayer var0, PartyBreakController.Session var1, long var2) {
      rejectCurrentSpot(var1);
      NavMover.clear(var1.navigation, "partyBreak.nav");
      if (isSeated(var0)) {
         clearSeatState(var0, true);
         var1.phase = PartyBreakController.Phase.EXITING;
         var1.phaseStartedAtMs = var2;
         return true;
      } else {
         releaseSpot(var0, var1.spot);
         var1.spot = null;
         clearSeatState(var0, true);
         if (!chooseSpot(var0, var1)) {
            finish(var0, var1, true);
            return false;
         } else {
            var1.phase = PartyBreakController.Phase.MOVING;
            var1.phaseStartedAtMs = var2;
            return true;
         }
      }
   }

   private static boolean tickExiting(IsoPlayer var0, PartyBreakController.Session var1, long var2) {
      NPCMovementUtil.stopMovement(var0, true);
      if (isSeated(var0) && var2 - var1.phaseStartedAtMs < 3000L) {
         clearSeatState(var0, true);
         return true;
      } else {
         if (isSeated(var0)) {
            forceClearSeatState(var0);
         }

         releaseSpot(var0, var1.spot);
         var1.spot = null;
         clearSeatState(var0, false);
         if (!chooseSpot(var0, var1)) {
            finish(var0, var1, true);
            return false;
         } else {
            return true;
         }
      }
   }

   private static boolean chooseSpot(IsoPlayer var0, PartyBreakController.Session var1) {
      for (PartyBreakController.BreakSpot var4 : seatCandidates(var0, var1)) {
         if (reserveSpot(var0, var4)) {
            var1.spot = var4;
            var1.phase = PartyBreakController.Phase.MOVING;
            var1.phaseStartedAtMs = System.currentTimeMillis();
            return true;
         }
      }

      for (PartyBreakController.BreakSpot var5 : groundCandidates(var0, var1)) {
         if (reserveSpot(var0, var5)) {
            var1.spot = var5;
            var1.phase = PartyBreakController.Phase.MOVING;
            var1.phaseStartedAtMs = System.currentTimeMillis();
            return true;
         }
      }

      return false;
   }

   private static List<PartyBreakController.BreakSpot> seatCandidates(IsoPlayer var0, PartyBreakController.Session var1) {
      ArrayList<BreakSpot> var2 = new ArrayList();
      IsoCell var3 = worldCell();
      if (var3 == null) {
         return var2;
      } else {
         Set var4 = Collections.newSetFromMap(new IdentityHashMap());

         for (int var5 = var1.zone.minX(); var5 <= var1.zone.maxX(); var5++) {
            for (int var6 = var1.zone.minY(); var6 <= var1.zone.maxY(); var6++) {
               IsoGridSquare var7 = var3.getGridSquare(var5, var6, var1.zone.z);
               if (var1.zone.contains(var7) && var7.getObjects() != null) {
                  for (int var8 = 0; var8 < var7.getObjects().size(); var8++) {
                     IsoObject var9 = var7.getObjects().get(var8);
                     if (var4.add(var9) && !var1.rejectedSeats.contains(var9)) {
                        PartyBreakController.BreakSpot var10 = seatSpot(var0, var1.zone, var9);
                        if (var10 != null) {
                           var2.add(var10);
                        }
                     }
                  }
               }
            }
         }

         var2.sort(Comparator.comparingDouble(var1x -> distanceSq(var0, var1x.x, var1x.y)));
         return var2;
      }
   }

   private static PartyBreakController.BreakSpot seatSpot(IsoPlayer var0, PartyBreakController.BreakZone var1, IsoObject var2) {
      if (seatAvailable(var0, var2) && var1.contains(var2.getSquare())) {
         SeatingManager var3 = SeatingManager.getInstance();
         if (var3 != null && var3.getTilePositionCount(var2) > 0) {
            PartyBreakController.BreakSpot var4 = null;
            double var5 = Double.MAX_VALUE;

            for (String var10 : new String[]{"N", "S", "W", "E"}) {
               for (String var14 : new String[]{"Front", "Left", "Right"}) {
                  Vector3f var15 = new Vector3f();

                  boolean var16;
                  try {
                     var16 = var3.getAdjacentPosition(var0, var2, var10, var14, "sitonfurniture", "SitOnFurniture" + var14, var15);
                  } catch (Throwable var20) {
                     var16 = false;
                  }

                  if (var16 && var1.contains(var15.x, var15.y, var1.z)) {
                     IsoGridSquare var17 = NavGrid.getSquare(floor(var15.x), floor(var15.y), var1.z);
                     if (NavGrid.isNavigationFloor(var17)) {
                        double var18 = distanceSq(var0, var15.x, var15.y);
                        if (var18 < var5) {
                           var5 = var18;
                           var4 = PartyBreakController.BreakSpot.seat(var2, var15.x, var15.y, var1.z, IsoDirections.fromString(var10), var14);
                        }
                     }
                  }
               }
            }

            return var4;
         } else {
            return null;
         }
      } else {
         return null;
      }
   }

   private static List<PartyBreakController.BreakSpot> groundCandidates(IsoPlayer var0, PartyBreakController.Session var1) {
      ArrayList<BreakSpot> var2 = new ArrayList();
      IsoCell var3 = worldCell();
      if (var3 == null) {
         return var2;
      } else {
         for (int var4 = var1.zone.minX(); var4 <= var1.zone.maxX(); var4++) {
            for (int var5 = var1.zone.minY(); var5 <= var1.zone.maxY(); var5++) {
               IsoGridSquare var6 = var3.getGridSquare(var4, var5, var1.zone.z);
               if (!var1.rejectedGround.contains(var6) && groundAvailable(var0, var1.zone, var6)) {
                  var2.add(PartyBreakController.BreakSpot.ground(var6, var6.getX() + 0.5F, var6.getY() + 0.5F, var6.getZ()));
               }
            }
         }

         var2.sort(Comparator.comparingDouble(var1x -> distanceSq(var0, var1x.x, var1x.y)));
         return var2;
      }
   }

   private static boolean reserveSpot(IsoPlayer var0, PartyBreakController.BreakSpot var1) {
      if (var1 == null) {
         return false;
      } else if (var1.seat != null) {
         IsoPlayer var3 = SEAT_RESERVATIONS.get(var1.seat);
         if (var3 != null && var3 != var0) {
            return false;
         } else if (!seatAvailable(var0, var1.seat)) {
            return false;
         } else {
            SEAT_RESERVATIONS.put(var1.seat, var0);
            return true;
         }
      } else {
         IsoPlayer var2 = GROUND_RESERVATIONS.get(var1.ground);
         if (var2 != null && var2 != var0) {
            return false;
         } else {
            GROUND_RESERVATIONS.put(var1.ground, var0);
            return true;
         }
      }
   }

   private static boolean validSpot(IsoPlayer var0, PartyBreakController.Session var1) {
      PartyBreakController.BreakSpot var2 = var1.spot;
      if (var2 == null || !var1.zone.contains(var2.x, var2.y, var2.z)) {
         return false;
      } else {
         return var2.seat != null
            ? SEAT_RESERVATIONS.get(var2.seat) == var0 && seatAvailable(var0, var2.seat)
            : GROUND_RESERVATIONS.get(var2.ground) == var0 && groundAvailable(var0, var1.zone, var2.ground);
      }
   }

   private static boolean prepareSeat(IsoPlayer var0, PartyBreakController.BreakSpot var1) {
      IsoObject var2 = var1.seat;
      if (!seatAvailable(var0, var2)) {
         return false;
      } else {
         try {
            var0.clearVariable("forceGetUp");
            var2.setSatChair(true);
            var0.setSitOnFurnitureObject(var2);
            var0.setSitOnFurnitureDirection(var1.direction);
            var0.setVariable("SitOnFurnitureDirection", var1.side);
            var0.faceDirection(beforeSitDirection(var1.direction, var1.side));
            return true;
         } catch (Throwable var4) {
            return false;
         }
      }
   }

   private static void requestSit(IsoPlayer var0, PartyBreakController.BreakSpot var1) {
      try {
         var0.clearVariable("forceGetUp");
         if (var1.seat != null) {
            var1.seat.setSatChair(true);
            var0.setSitOnFurnitureObject(var1.seat);
            var0.setSitOnFurnitureDirection(var1.direction);
            var0.setVariable("SitOnFurnitureDirection", var1.side);
            var0.reportEvent("EventSitOnFurniture");
            var0.faceDirection(var1.direction);
         } else {
            var0.reportEvent("EventSitOnGround");
         }
      } catch (Throwable var3) {
      }
   }

   private static boolean groundSitTransitionActive(IsoPlayer var0) {
      try {
         return var0.getVariableBoolean("SitGroundStarted") && !var0.getVariableBoolean("forceGetUp");
      } catch (Throwable var2) {
         return false;
      }
   }

   private static IsoDirections beforeSitDirection(IsoDirections var0, String var1) {
      if ("Front".equals(var1)) {
         return var0;
      } else if (var0 == IsoDirections.N) {
         return "Left".equals(var1) ? IsoDirections.E : IsoDirections.W;
      } else if (var0 == IsoDirections.S) {
         return "Left".equals(var1) ? IsoDirections.W : IsoDirections.E;
      } else if (var0 == IsoDirections.W) {
         return "Left".equals(var1) ? IsoDirections.N : IsoDirections.S;
      } else {
         return "Left".equals(var1) ? IsoDirections.S : IsoDirections.N;
      }
   }

   private static boolean isSeatedAt(IsoPlayer var0, PartyBreakController.BreakSpot var1) {
      if (var0 != null && var1 != null) {
         try {
            return var1.seat != null
               ? var0.isSittingOnFurniture() && var0.isSitOnFurnitureObject(var1.seat)
               : var0.isSitOnGround() && var0.getSquare() == var1.ground;
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isSeated(IsoPlayer var0) {
      try {
         return var0 != null && (var0.isSittingOnFurniture() || var0.isSitOnGround());
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean seatAvailable(IsoPlayer var0, IsoObject var1) {
      if (var1 != null && var1.getSquare() != null && var1.getObjectIndex() >= 0) {
         try {
            return !var1.isFurnitureOccupied(var0);
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean groundAvailable(IsoPlayer var0, PartyBreakController.BreakZone var1, IsoGridSquare var2) {
      if (var2 != null && var1.contains(var2) && NavGrid.isNavigationFloor(var2)) {
         IsoPlayer var3 = GROUND_RESERVATIONS.get(var2);
         if (var3 != null && var3 != var0) {
            return false;
         } else {
            try {
               return var2 == var0.getSquare() || var2.isFree(true);
            } catch (Throwable var5) {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static void rejectCurrentSpot(PartyBreakController.Session var0) {
      if (var0 != null && var0.spot != null) {
         if (var0.spot.seat != null) {
            var0.rejectedSeats.add(var0.spot.seat);
         } else if (var0.spot.ground != null) {
            var0.rejectedGround.add(var0.spot.ground);
         }
      }
   }

   private static void releaseSpot(IsoPlayer var0, PartyBreakController.BreakSpot var1) {
      if (var1 != null) {
         if (var1.seat != null) {
            if (SEAT_RESERVATIONS.get(var1.seat) == var0) {
               SEAT_RESERVATIONS.remove(var1.seat);

               try {
                  var1.seat.setSatChair(false);
               } catch (Throwable var3) {
               }
            }
         } else if (GROUND_RESERVATIONS.get(var1.ground) == var0) {
            GROUND_RESERVATIONS.remove(var1.ground);
         }
      }
   }

   private static void finish(IsoPlayer var0, PartyBreakController.Session var1, boolean var2) {
      SESSIONS.remove(var0);
      NavMover.clear(var1.navigation, "partyBreak.nav");
      releaseSpot(var0, var1.spot);
      clearSeatState(var0, var2);
      NPCMovementUtil.stopMovement(var0, true);
   }

   private static void clearSeatState(IsoPlayer var0, boolean var1) {
      if (var0 != null) {
         try {
            var0.setIsResting(false);
         } catch (Throwable var4) {
         }

         if (var1) {
            try {
               if (var0.isSittingOnFurniture() || var0.isSitOnGround()) {
                  var0.setVariable("forceGetUp", true);
               }
            } catch (Throwable var5) {
            }
         }

         try {
            if (!var0.isSittingOnFurniture()) {
               var0.setSitOnFurnitureObject(null);
            }
         } catch (Throwable var3) {
         }
      }
   }

   private static void forceClearSeatState(IsoPlayer var0) {
      try {
         var0.setSitOnGround(false);
      } catch (Throwable var5) {
      }

      try {
         var0.setSittingOnFurniture(false);
      } catch (Throwable var4) {
      }

      try {
         var0.setSitOnFurnitureObject(null);
      } catch (Throwable var3) {
      }

      try {
         var0.clearVariable("forceGetUp");
      } catch (Throwable var2) {
      }
   }

   private static void setTask(IsoPlayer var0) {
      if (var0 instanceof IsoNPC) {
         IsoNPC var1 = (IsoNPC)var0;
         if (var1.getNPCData() != null) {
            var1.getNPCData().currentSafehouseTask = "PARTY_TAKING_BREAK";
         }
      }
   }

   private static float endurance(IsoPlayer var0) {
      try {
         return var0.getStats().get(CharacterStat.ENDURANCE);
      } catch (Throwable var2) {
         return 1.0F;
      }
   }

   private static double distanceSq(IsoPlayer var0, float var1, float var2) {
      if (var0 == null) {
         return Double.MAX_VALUE;
      } else {
         double var3 = var0.getX() - var1;
         double var5 = var0.getY() - var2;
         return var3 * var3 + var5 * var5;
      }
   }

   private static IsoCell worldCell() {
      return IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
   }

   private static int floor(float var0) {
      return (int)Math.floor(var0);
   }

   private static boolean isLiving(IsoPlayer var0) {
      try {
         return var0 != null && var0.isAlive() && !var0.isDead();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean outsideLivePartyZone(IsoPlayer var0, PartyBreakController.Session var1) {
      if (!isLiving(var1.leader)) {
         return true;
      } else if (var0 != null && var0.getSquare() != null) {
         if (var1.leader.getSquare() != null) {
            var1.leaderX = var1.leader.getX();
            var1.leaderY = var1.leader.getY();
            var1.leaderZ = NavGrid.levelOf(var1.leader);
         }

         if (NavGrid.levelOf(var0) != var1.leaderZ) {
            return true;
         } else {
            float var2 = var0.getX() - var1.leaderX;
            float var3 = var0.getY() - var1.leaderY;
            return var2 * var2 + var3 * var3 > 36.0F;
         }
      } else {
         return false;
      }
   }

   private static final class BreakSpot {
      final IsoObject seat;
      final IsoGridSquare ground;
      final float x;
      final float y;
      final int z;
      final IsoDirections direction;
      final String side;

      private BreakSpot(IsoObject var1, IsoGridSquare var2, float var3, float var4, int var5, IsoDirections var6, String var7) {
         this.seat = var1;
         this.ground = var2;
         this.x = var3;
         this.y = var4;
         this.z = var5;
         this.direction = var6;
         this.side = var7;
      }

      static PartyBreakController.BreakSpot seat(IsoObject var0, float var1, float var2, int var3, IsoDirections var4, String var5) {
         return new PartyBreakController.BreakSpot(var0, null, var1, var2, var3, var4, var5);
      }

      static PartyBreakController.BreakSpot ground(IsoGridSquare var0, float var1, float var2, int var3) {
         return new PartyBreakController.BreakSpot(null, var0, var1, var2, var3, IsoDirections.S, "Front");
      }
   }

   private static final class BreakZone {
      final float centerX;
      final float centerY;
      final int z;

      private BreakZone(float var1, float var2, int var3) {
         this.centerX = var1;
         this.centerY = var2;
         this.z = var3;
      }

      static PartyBreakController.BreakZone around(IsoPlayer var0) {
         return new PartyBreakController.BreakZone(var0.getX(), var0.getY(), NavGrid.levelOf(var0));
      }

      int minX() {
         return PartyBreakController.floor(this.centerX - 6.0F);
      }

      int maxX() {
         return PartyBreakController.floor(this.centerX + 6.0F);
      }

      int minY() {
         return PartyBreakController.floor(this.centerY - 6.0F);
      }

      int maxY() {
         return PartyBreakController.floor(this.centerY + 6.0F);
      }

      boolean contains(IsoGridSquare var1) {
         return var1 != null && this.contains(var1.getX() + 0.5F, var1.getY() + 0.5F, var1.getZ());
      }

      boolean contains(float var1, float var2, int var3) {
         if (var3 != this.z) {
            return false;
         } else {
            float var4 = var1 - this.centerX;
            float var5 = var2 - this.centerY;
            return var4 * var4 + var5 * var5 <= 36.0F;
         }
      }
   }

   private static enum Phase {
      MOVING,
      TURNING,
      SITTING,
      RESTING,
      EXITING;
   }

   private static final class Session {
      final IsoPlayer leader;
      final PartyBreakController.BreakZone zone;
      final Blackboard navigation = new Blackboard();
      final Set<IsoObject> rejectedSeats = Collections.newSetFromMap(new IdentityHashMap<>());
      final Set<IsoGridSquare> rejectedGround = Collections.newSetFromMap(new IdentityHashMap<>());
      PartyBreakController.BreakSpot spot;
      PartyBreakController.Phase phase = PartyBreakController.Phase.MOVING;
      long phaseStartedAtMs;
      long lastSitRequestAtMs;
      float leaderX;
      float leaderY;
      int leaderZ;

      Session(IsoPlayer var1, PartyBreakController.BreakZone var2) {
         this.leader = var1;
         this.zone = var2;
         this.leaderX = var2.centerX;
         this.leaderY = var2.centerY;
         this.leaderZ = var2.z;
      }
   }
}
