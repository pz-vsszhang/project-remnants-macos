package npcfw.nav;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CombatLocomotion;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import zombie.ai.State;
import zombie.ai.states.ClimbOverFenceState;
import zombie.ai.states.ClimbOverWallState;
import zombie.ai.states.ClimbThroughWindowState;
import zombie.ai.states.IdleState;
import zombie.ai.states.OpenWindowState;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.random.Rand;
import zombie.iso.IsoDirections;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoDoor;
import zombie.iso.objects.IsoThumpable;
import zombie.iso.objects.IsoWindow;
import zombie.iso.objects.IsoWindowFrame;
import zombie.scripting.objects.MoodleType;

public final class NavInteract {
   private static final int TALL_FENCE_CLEAR_SUCCESS_CHANCE = 80;
   private static final long TALL_FENCE_SUCCESS_COOLDOWN_MS = 5000L;
   private static final long TALL_FENCE_FAIL_COOLDOWN_MS = 1000L;
   private static final Map<IsoPlayer, NavInteract.TallFenceAttempt> TALL_FENCE_ATTEMPTS = new WeakHashMap<>();
   private static final Map<IsoPlayer, NavInteract.WindowAttempt> WINDOW_ATTEMPTS = new WeakHashMap<>();
   private static final long WINDOW_STATE_START_TIMEOUT_MS = 1500L;
   private static final long WINDOW_ACTION_TIMEOUT_MS = 4000L;
   private static final long WINDOW_RETRY_COOLDOWN_MS = 12000L;
   private static final Map<IsoObject, NavInteract.DoorPassage> ACTIVE_DOORS = new WeakHashMap<>();
   private static final long UNUSED_TRACKING_EXPIRY_MS = 15000L;
   private static final long POST_CROSS_TRACKING_EXPIRY_MS = 6000L;
   private static final long CLOSE_SETTLE_MS = 500L;
   private static final long INTENT_STALE_MS = 3500L;
   private static final long EXPECTED_FOLLOWER_TIMEOUT_MS = 8000L;
   private static final long CROSSING_SAMPLE_WINDOW_MS = 1400L;
   private static final float PARTY_TRAIL_DIST_SQ = 100.0F;
   private static final float PLAYER_TRAIL_DIST_SQ = 36.0F;
   private static final float STABLE_FROM_PROGRESS = 0.38F;
   private static final float STABLE_TO_PROGRESS = 0.62F;
   private static final float APPROACH_MIN_PROGRESS = -0.65F;
   private static final float APPROACH_MAX_PROGRESS = 1.65F;
   private static final float APPROACH_HALF_WIDTH = 1.05F;
   private static final float DOORWAY_MIN_PROGRESS = 0.12F;
   private static final float DOORWAY_MAX_PROGRESS = 0.88F;
   private static final float DOORWAY_HALF_WIDTH = 0.78F;
   private static final float CLOSE_REACH_DIST_SQ = 2.7224998F;
   private static long lastDoorCoordinatorTickAt;

   private NavInteract() {
   }

   public static NavInteract.Result tryInteract(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2) {
      return tryInteract(var0, var1, var2, true);
   }

   public static NavInteract.Result tryInteract(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2, boolean var3) {
      if (var1 != null && var2 != null) {
         NavInteract.Result var4 = continueActiveInteraction(var0);
         if (var4 != NavInteract.Result.NONE) {
            return var4;
         } else {
            int var5 = var2.getX() - var1.getX();
            int var6 = var2.getY() - var1.getY();
            IsoObject var7 = var1.getDoorTo(var2);
            if (var7 != null) {
               if (CombatLocomotion.prepareDoor(var0, var7, var1, var2, isDoorOpen(var7))) {
                  return NavInteract.Result.WAITING;
               } else {
                  if (var7 instanceof IsoDoor) {
                     IsoDoor var14 = (IsoDoor)var7;
                     if (!var14.IsOpen() && var14.couldBeOpen(var0)) {
                        var14.ToggleDoor(var0);
                        if (var14.IsOpen()) {
                           rememberOpenedDoor(var0, var14, var1, var2);
                           return CombatLocomotion.prepareDoor(var0, var14, var1, var2, true) ? NavInteract.Result.WAITING : NavInteract.Result.OPENED;
                        }

                        return NavInteract.Result.BLOCKED;
                     }

                     if (var14.IsOpen()) {
                        observeOpenDoor(var0, var14, var1, var2);
                     }
                  } else if (var7 instanceof IsoThumpable) {
                     IsoThumpable var15 = (IsoThumpable)var7;
                     if (var15.isDoor() && !var15.IsOpen() && var15.couldBeOpen(var0)) {
                        var15.ToggleDoor(var0);
                        if (var15.IsOpen()) {
                           rememberOpenedDoor(var0, var15, var1, var2);
                           return CombatLocomotion.prepareDoor(var0, var15, var1, var2, true) ? NavInteract.Result.WAITING : NavInteract.Result.OPENED;
                        }

                        return NavInteract.Result.BLOCKED;
                     }

                     if (var15.isDoor() && var15.IsOpen()) {
                        observeOpenDoor(var0, var15, var1, var2);
                     }
                  }

                  return NavInteract.Result.NONE;
               }
            } else if (var5 != 0 && var6 != 0) {
               return NavInteract.Result.NONE;
            } else {
               IsoObject var8 = NavGrid.garageDoorTo(var1, var2);
               if (var8 != null) {
                  NavInteract.Result var16 = tryGarageDoor(var0, var1, var2, var8);
                  return var16 != NavInteract.Result.NONE ? var16 : NavInteract.Result.NONE;
               } else {
                  IsoObject var9 = NavGrid.windowEdgeObject(var1, var2);
                  if (var9 != null) {
                     NavInteract.Result var17 = tryWindow(var0, var1, var2, var9);
                     return var17 != NavInteract.Result.NONE ? var17 : NavInteract.Result.NONE;
                  } else {
                     NavGrid.FenceKind var10 = NavGrid.fenceEdgeKind(var1, var2);
                     if (var10 == NavGrid.FenceKind.NONE) {
                        return NavInteract.Result.NONE;
                     } else if (!NavGrid.canStep(var1, var2)) {
                        return NavInteract.Result.NONE;
                     } else {
                        IsoDirections var11 = directionOf(var5, var6);
                        if (var11 == null) {
                           return NavInteract.Result.NONE;
                        } else {
                           try {
                              if (var10 == NavGrid.FenceKind.LOW) {
                                 var0.climbOverFence(var11);
                                 return NavInteract.Result.CLIMBING;
                              }

                              if (var10 == NavGrid.FenceKind.TALL) {
                                 if (var3 && !isTallFenceCoolingDown(var0, var1, var2)) {
                                    boolean var12 = prepareTallFenceOutcome(var0);
                                    if (var0.climbOverWall(var11)) {
                                       rememberTallFenceAttempt(var0, var1, var2, var12 ? 5000L : 1000L);
                                       return NavInteract.Result.CLIMBING;
                                    }

                                    rememberTallFenceAttempt(var0, var1, var2, 1000L);
                                    return NavInteract.Result.BLOCKED;
                                 }

                                 return NavInteract.Result.BLOCKED;
                              }
                           } catch (Exception var13) {
                              return NavInteract.Result.NONE;
                           }

                           return NavInteract.Result.NONE;
                        }
                     }
                  }
               }
            }
         }
      } else {
         return NavInteract.Result.NONE;
      }
   }

   public static NavInteract.Result continueActiveInteraction(IsoPlayer var0) {
      if (var0 == null) {
         return NavInteract.Result.NONE;
      } else {
         try {
            State var1 = var0.getCurrentState();
            if (var1 == OpenWindowState.instance()) {
               return continueWindowOpening(var0);
            }

            if (var1 == ClimbOverFenceState.instance() || var1 == ClimbThroughWindowState.instance() || var1 == ClimbOverWallState.instance()) {
               return NavInteract.Result.CLIMBING;
            }
         } catch (Throwable var2) {
         }

         return NavInteract.Result.NONE;
      }
   }

   public static void recoverStalledInteraction(IsoPlayer var0) {
      if (var0 != null) {
         try {
            if (var0.getCurrentState() == OpenWindowState.instance()) {
               IsoWindow var1 = var0.get(OpenWindowState.WINDOW);
               if (var1 != null) {
                  blockWindowAttempt(var0, var1, System.currentTimeMillis());
               }
            }
         } catch (Throwable var3) {
         }

         cancelWindowOpening(var0);

         try {
            var0.setVariable("ClimbFence", false);
            var0.setVariable("ClimbWindow", false);
            var0.changeState(IdleState.instance());
         } catch (Throwable var2) {
         }
      }
   }

   public static void onDoorToggled(IsoGameCharacter var0, IsoObject var1) {
      if (var1 != null) {
         if (!isDoorOpen(var1)) {
            synchronized (ACTIVE_DOORS) {
               NavInteract.DoorPassage var9 = ACTIVE_DOORS.get(var1);
               if (var9 != null) {
                  var9.observedClosed = true;
               }
            }
         } else {
            IsoGridSquare var2 = var1.getSquare();
            IsoGridSquare var3 = oppositeSquare(var1);
            if (var2 != null && var3 != null) {
               IsoGridSquare var4 = var0 != null ? var0.getCurrentSquare() : null;
               IsoGridSquare var5 = var4 == var3 ? var3 : var2;
               IsoGridSquare var6 = var5 == var2 ? var3 : var2;
               rememberOpenedDoor(var0, var1, var5, var6);
            }
         }
      }
   }

   public static void tickDoorDiscipline(IsoPlayer var0) {
      if (var0 != null) {
         long var1 = System.currentTimeMillis();
         if (var1 != lastDoorCoordinatorTickAt) {
            lastDoorCoordinatorTickAt = var1;
            synchronized (ACTIVE_DOORS) {
               Iterator var4 = ACTIVE_DOORS.entrySet().iterator();

               while (var4.hasNext()) {
                  NavInteract.DoorPassage var5 = (NavInteract.DoorPassage)((Entry)var4.next()).getValue();
                  if (var5.observedClosed || !isDoorOpen(var5.door)) {
                     var4.remove();
                  } else if (!doorStillOnEdge(var5)) {
                     var4.remove();
                  } else {
                     discoverDoorwayCharacters(var5, var1);
                     updateTraversals(var5, var1);
                     long var6 = var1 - var5.openedAt;
                     long var8 = var5.lastCrossedAt > 0L ? var1 - var5.lastCrossedAt : Long.MAX_VALUE;
                     boolean var10 = var5.anyCrossed ? var8 >= 6000L : var6 >= 15000L;
                     if (var10) {
                        var4.remove();
                     } else {
                        boolean var11 = hasPendingTraversal(var5, var1);
                        boolean var12 = characterInDoorway(null, var5);
                        if (traversalReadyToClose(var5.anyCrossed, var11, var12, var8)) {
                           IsoNPC var13 = choosePhysicalCloser(var5);
                           if (var13 != null) {
                              boolean var14 = closeDoor(var13, var5.door);
                              if (var14 || var5.observedClosed) {
                                 var4.remove();
                              }
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public static void clearDoorDiscipline(IsoPlayer var0) {
      if (var0 != null) {
         synchronized (WINDOW_ATTEMPTS) {
            WINDOW_ATTEMPTS.remove(var0);
         }

         synchronized (ACTIVE_DOORS) {
            for (NavInteract.DoorPassage var3 : ACTIVE_DOORS.values()) {
               var3.traversals.remove(var0);
               if (var3.lastNpcCrosser == var0) {
                  var3.lastNpcCrosser = null;
               }
            }
         }
      }
   }

   static float passageProgress(float var0, float var1, int var2, int var3, int var4, int var5) {
      float var6 = var4 - var2;
      float var7 = var5 - var3;
      float var8 = var2 + 0.5F;
      float var9 = var3 + 0.5F;
      return (var0 - var8) * var6 + (var1 - var9) * var7;
   }

   static boolean crossedDoorPlane(float var0, float var1, int var2, int var3, int var4, boolean var5, boolean var6) {
      if (var2 != 0 && var3 == var2 && var4 == -var2 && var5 && var6) {
         return var2 < 0 ? var1 > var0 : var1 < var0;
      } else {
         return false;
      }
   }

   static boolean traversalReadyToClose(boolean var0, boolean var1, boolean var2, long var3) {
      return var0 && !var1 && !var2 && var3 >= 500L;
   }

   private static void rememberOpenedDoor(IsoGameCharacter var0, IsoObject var1, IsoGridSquare var2, IsoGridSquare var3) {
      if (var1 != null && var2 != null && var3 != null) {
         long var4 = System.currentTimeMillis();
         synchronized (ACTIVE_DOORS) {
            NavInteract.DoorPassage var7 = ACTIVE_DOORS.get(var1);
            boolean var8 = var7 != null && var7.matchesEdge(var2, var3);
            if (var7 == null || var7.observedClosed || !var8) {
               var7 = new NavInteract.DoorPassage(var1, var2.getX(), var2.getY(), var3.getX(), var3.getY(), var2.getZ(), var4);
               ACTIVE_DOORS.put(var1, var7);
            }

            registerTraversal(var7, var0, var4, true, false);
         }
      }
   }

   private static void observeOpenDoor(IsoGameCharacter var0, IsoObject var1, IsoGridSquare var2, IsoGridSquare var3) {
      if (var1 != null && var2 != null && var3 != null) {
         long var4 = System.currentTimeMillis();
         synchronized (ACTIVE_DOORS) {
            NavInteract.DoorPassage var7 = ACTIVE_DOORS.get(var1);
            if (var7 == null || var7.observedClosed || !var7.matchesEdge(var2, var3)) {
               var7 = new NavInteract.DoorPassage(var1, var2.getX(), var2.getY(), var3.getX(), var3.getY(), var2.getZ(), var4);
               ACTIVE_DOORS.put(var1, var7);
            }

            registerTraversal(var7, var0, var4, true, false);
         }
      }
   }

   private static void discoverDoorwayCharacters(NavInteract.DoorPassage var0, long var1) {
      IsoGridSquare var3 = NavGrid.getSquare(var0.fromX, var0.fromY, var0.z);
      IsoGridSquare var4 = NavGrid.getSquare(var0.toX, var0.toY, var0.z);
      discoverDoorwayCharacters(var0, var3, var1);
      discoverDoorwayCharacters(var0, var4, var1);
   }

   private static void discoverDoorwayCharacters(NavInteract.DoorPassage var0, IsoGridSquare var1, long var2) {
      if (var1 != null) {
         for (IsoMovingObject var5 : var1.getMovingObjects()) {
            if (var5 instanceof IsoGameCharacter) {
               IsoGameCharacter var6 = (IsoGameCharacter)var5;
               float var7 = var0.progress(var6);
               float var8 = var0.perpendicular(var6);
               if (!(var7 < 0.12F) && !(var7 > 0.88F) && !(var8 > 0.78F)) {
                  registerTraversal(var0, var6, var2, false, false);
               }
            }
         }
      }
   }

   private static void registerTraversal(NavInteract.DoorPassage var0, IsoGameCharacter var1, long var2, boolean var4, boolean var5) {
      if (var0 != null && var1 != null && !var1.isDead() && currentLevel(var1) == var0.z) {
         NavInteract.DoorTraversal var6 = var0.traversals.get(var1);
         if (var6 == null) {
            float var7 = var0.progress(var1);
            var6 = new NavInteract.DoorTraversal(stableSide(var7), var7, var2);
            var0.traversals.put(var1, var6);
         }

         var6.explicitIntent |= var4;
         var6.expectedFollower |= var5;
         var6.lastRelevantAt = var2;
      }
   }

   private static void updateTraversals(NavInteract.DoorPassage var0, long var1) {
      ArrayList<NavInteract.PartyCrossing> var3 = new ArrayList();
      Iterator var4 = var0.traversals.entrySet().iterator();

      while (var4.hasNext()) {
         Entry var5 = (Entry)var4.next();
         IsoGameCharacter var6 = (IsoGameCharacter)var5.getKey();
         NavInteract.DoorTraversal var7 = (NavInteract.DoorTraversal)var5.getValue();
         if (var6 != null && !var6.isDead() && currentLevel(var6) == var0.z) {
            float var8 = var0.progress(var6);
            float var9 = var0.perpendicular(var6);
            boolean var10 = var8 >= -0.65F && var8 <= 1.65F && var9 <= 1.05F;
            long var11 = var7.lastNearAt;
            if (var10) {
               var7.lastNearAt = var1;
            }

            int var13 = stableSide(var8);
            boolean var14 = var11 > 0L && var1 - var11 <= 1400L;
            int var15 = var7.crossed ? var7.lastStableSide : var7.startSide;
            if (crossedDoorPlane(var7.lastProgress, var8, var15, var7.lastStableSide, var13, var14, var10)) {
               var7.crossed = true;
               var0.anyCrossed = true;
               var0.lastCrossedAt = var1;
               var0.lastDestinationSide = var13;
               if (var6 instanceof IsoNPC) {
                  var0.lastNpcCrosser = (IsoNPC)var6;
               }

               if (isPartyCharacter(var6)) {
                  var3.add(new NavInteract.PartyCrossing(var6, var15));
               }
            }

            var7.lastProgress = var8;
            if (var13 != 0) {
               var7.lastStableSide = var13;
            }

            if (!var7.crossed) {
               long var16 = var7.expectedFollower ? 8000L : 3500L;
               boolean var18 = var1 - var7.lastRelevantAt > var16 && var1 - var7.lastNearAt > var16;
               if (var18) {
                  var4.remove();
               }
            }
         } else {
            var4.remove();
         }
      }

      for (NavInteract.PartyCrossing var20 : var3) {
         snapshotGenuineTrailingParty(var0, var20.character, var20.sourceSide, var1);
      }
   }

   private static void snapshotGenuineTrailingParty(NavInteract.DoorPassage var0, IsoGameCharacter var1, int var2, long var3) {
      if (isPartyCharacter(var1) && var2 != 0) {
         try {
            for (IsoNPC var6 : new ArrayList<>(NPCManager.getInstance().getPhasedInNPCs())) {
               if (var6 != null && var6 != var1 && NPCManager.isActivePartyMember(var6) && isGenuineFollowerAcross(var0, var6, var2)) {
                  registerTraversal(var0, var6, var3, false, true);
               }
            }
         } catch (Throwable var8) {
         }

         if (var1 instanceof IsoNPC) {
            try {
               Blackboard var9 = ((IsoNPC)var1).getBlackboard();
               IsoMovingObject var10 = var9 != null ? var9.getFollowTarget() : null;
               if (!(var10 instanceof IsoPlayer)
                  || ((IsoPlayer)var10).isNpc()
                  || currentLevel((IsoPlayer)var10) != var0.z
                  || stableSide(var0.progress((IsoPlayer)var10)) != var2
                  || var0.distanceSqToMidpoint((IsoPlayer)var10) > 36.0F) {
                  return;
               }

               registerTraversal(var0, (IsoPlayer)var10, var3, false, true);
            } catch (Throwable var7) {
            }
         }
      }
   }

   private static boolean isGenuineFollowerAcross(NavInteract.DoorPassage var0, IsoNPC var1, int var2) {
      if (currentLevel(var1) == var0.z && stableSide(var0.progress(var1)) == var2 && !(var0.distanceSqToMidpoint(var1) > 100.0F)) {
         Blackboard var3 = var1.getBlackboard();
         if (var3 != null && var3.getOrder() == Blackboard.OrderType.FOLLOW) {
            IsoMovingObject var4 = var3.getFollowTarget();
            return var4 instanceof IsoGameCharacter
               && currentLevel((IsoGameCharacter)var4) == var0.z
               && stableSide(var0.progress((IsoGameCharacter)var4)) == -var2;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean hasPendingTraversal(NavInteract.DoorPassage var0, long var1) {
      for (NavInteract.DoorTraversal var4 : var0.traversals.values()) {
         if (var4 != null && !var4.crossed) {
            long var5 = var4.expectedFollower ? 8000L : 3500L;
            if ((var4.explicitIntent || var4.expectedFollower) && (var1 - var4.lastRelevantAt <= var5 || var1 - var4.lastNearAt <= var5)) {
               return true;
            }
         }
      }

      return false;
   }

   private static IsoNPC choosePhysicalCloser(NavInteract.DoorPassage var0) {
      if (canPhysicallyClose(var0.lastNpcCrosser, var0)) {
         return var0.lastNpcCrosser;
      } else {
         IsoNPC var1 = null;
         float var2 = Float.MAX_VALUE;

         for (Entry var4 : var0.traversals.entrySet()) {
            if (var4.getKey() instanceof IsoNPC && ((NavInteract.DoorTraversal)var4.getValue()).crossed) {
               IsoNPC var5 = (IsoNPC)var4.getKey();
               if (canPhysicallyClose(var5, var0)) {
                  float var6 = var0.distanceSqToMidpoint(var5);
                  if (var6 < var2) {
                     var1 = var5;
                     var2 = var6;
                  }
               }
            }
         }

         return var1;
      }
   }

   private static boolean canPhysicallyClose(IsoNPC var0, NavInteract.DoorPassage var1) {
      if (var0 != null
         && !var0.isDead()
         && !var0.isAiming()
         && !var0.isStrafing()
         && (var0.getBlackboard() == null || !var0.getBlackboard().getBool("inCombat", false))
         && currentLevel(var0) == var1.z
         && var0.getVehicle() == null
         && !(var1.distanceSqToMidpoint(var0) > 2.7224998F)
         && (var1.lastDestinationSide == 0 || stableSide(var1.progress(var0)) == var1.lastDestinationSide)) {
         try {
            State var2 = var0.getCurrentState();
            if (var2 == ClimbOverFenceState.instance()
               || var2 == ClimbThroughWindowState.instance()
               || var2 == ClimbOverWallState.instance()
               || var2 == OpenWindowState.instance()) {
               return false;
            }
         } catch (Throwable var3) {
         }

         return true;
      } else {
         return false;
      }
   }

   private static boolean isPartyCharacter(IsoGameCharacter var0) {
      return var0 instanceof IsoNPC ? NPCManager.isActivePartyMember((IsoNPC)var0) : var0 instanceof IsoPlayer && !((IsoPlayer)var0).isNpc();
   }

   private static int stableSide(float var0) {
      if (var0 <= 0.38F) {
         return -1;
      } else {
         return var0 >= 0.62F ? 1 : 0;
      }
   }

   private static boolean doorStillOnEdge(NavInteract.DoorPassage var0) {
      IsoGridSquare var1 = NavGrid.getSquare(var0.fromX, var0.fromY, var0.z);
      IsoGridSquare var2 = NavGrid.getSquare(var0.toX, var0.toY, var0.z);
      return var1 != null && var2 != null ? var1.getDoorTo(var2) == var0.door || var2.getDoorTo(var1) == var0.door : false;
   }

   private static boolean characterInDoorway(IsoPlayer var0, NavInteract.DoorPassage var1) {
      IsoGridSquare var2 = NavGrid.getSquare(var1.fromX, var1.fromY, var1.z);
      IsoGridSquare var3 = NavGrid.getSquare(var1.toX, var1.toY, var1.z);
      return characterInDoorway(var0, var1, var2) || characterInDoorway(var0, var1, var3);
   }

   private static boolean characterInDoorway(IsoPlayer var0, NavInteract.DoorPassage var1, IsoGridSquare var2) {
      if (var2 == null) {
         return false;
      } else {
         float var3 = (var1.fromX + var1.toX + 1.0F) * 0.5F;
         float var4 = (var1.fromY + var1.toY + 1.0F) * 0.5F;
         boolean var5 = var1.fromX != var1.toX;

         for (IsoMovingObject var7 : var2.getMovingObjects()) {
            if (var7 != var0 && var7 instanceof IsoGameCharacter) {
               IsoGameCharacter var8 = (IsoGameCharacter)var7;
               if (NavGrid.levelOf(var8) == var1.z) {
                  float var9 = passageProgress(var8.getX(), var8.getY(), var1.fromX, var1.fromY, var1.toX, var1.toY);
                  if (!(var9 < 0.12F) && !(var9 > 0.88F)) {
                     float var10 = var5 ? Math.abs(var8.getY() - var4) : Math.abs(var8.getX() - var3);
                     if (var10 <= 0.78F) {
                        return true;
                     }
                  }
               }
            }
         }

         return false;
      }
   }

   private static boolean closeDoor(IsoGameCharacter var0, IsoObject var1) {
      try {
         IsoGridSquare var2 = var1 != null ? var1.getSquare() : null;
         IsoGridSquare var3 = oppositeSquare(var1);
         if (var0 != null && var2 != null && var3 != null) {
            float var4 = (var2.getX() + var3.getX() + 1.0F) * 0.5F;
            float var5 = (var2.getY() + var3.getY() + 1.0F) * 0.5F;
            var0.faceLocationF(var4, var5);
         }

         if (var1 instanceof IsoDoor) {
            IsoDoor var8 = (IsoDoor)var1;
            if (var8.IsOpen()) {
               var8.ToggleDoor(var0);
            }

            return !var8.IsOpen();
         }

         if (var1 instanceof IsoThumpable) {
            IsoThumpable var7 = (IsoThumpable)var1;
            if (!var7.isDoor()) {
               return true;
            }

            if (var7.IsOpen()) {
               var7.ToggleDoor(var0);
            }

            return !var7.IsOpen();
         }
      } catch (Throwable var6) {
      }

      return false;
   }

   private static boolean isDoorOpen(IsoObject var0) {
      if (var0 instanceof IsoDoor) {
         return ((IsoDoor)var0).IsOpen();
      } else if (!(var0 instanceof IsoThumpable)) {
         return false;
      } else {
         IsoThumpable var1 = (IsoThumpable)var0;
         return var1.isDoor() && var1.IsOpen();
      }
   }

   private static IsoGridSquare oppositeSquare(IsoObject var0) {
      if (var0 instanceof IsoDoor) {
         return ((IsoDoor)var0).getOppositeSquare();
      } else if (var0 instanceof IsoThumpable) {
         IsoThumpable var1 = (IsoThumpable)var0;
         return var1.isDoor() ? var1.getOppositeSquare() : null;
      } else {
         return null;
      }
   }

   private static int currentLevel(IsoGameCharacter var0) {
      return var0 != null ? NavGrid.levelOf(var0) : Integer.MIN_VALUE;
   }

   private static boolean prepareTallFenceOutcome(IsoPlayer var0) {
      int var1 = 0;

      try {
         var1 = var0.getMoodles().getMoodleLevel(MoodleType.HEAVY_LOAD);
      } catch (Exception var5) {
      }

      int var2 = var1 <= 0 ? 80 : Math.max(5, 45 - (var1 - 1) * 15);
      boolean var3 = Rand.Next(100) < var2;
      boolean var4 = !var3 || var1 > 0 && Rand.Next(100) < 60;
      var0.setClimbOverWallSuccess(var3);
      var0.setClimbOverWallStruggle(var4);
      return var3;
   }

   private static boolean isTallFenceCoolingDown(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2) {
      NavInteract.TallFenceAttempt var3 = TALL_FENCE_ATTEMPTS.get(var0);
      if (var3 == null) {
         return false;
      } else {
         return System.currentTimeMillis() > var3.blockedUntilMs ? false : var3.edgeKey.equals(edgeKey(var1, var2));
      }
   }

   private static void rememberTallFenceAttempt(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2, long var3) {
      TALL_FENCE_ATTEMPTS.put(var0, new NavInteract.TallFenceAttempt(edgeKey(var1, var2), System.currentTimeMillis() + var3));
   }

   private static String edgeKey(IsoGridSquare var0, IsoGridSquare var1) {
      String var2 = squareKey(var0);
      String var3 = squareKey(var1);
      return var2.compareTo(var3) <= 0 ? var2 + "|" + var3 : var3 + "|" + var2;
   }

   private static String squareKey(IsoGridSquare var0) {
      return var0.getX() + "," + var0.getY() + "," + var0.getZ();
   }

   static boolean isWindowTemporarilyBlocked(IsoPlayer var0, IsoObject var1) {
      if (var0 != null && var1 != null) {
         long var2 = System.currentTimeMillis();
         synchronized (WINDOW_ATTEMPTS) {
            NavInteract.WindowAttempt var5 = WINDOW_ATTEMPTS.get(var0);
            if (var5 == null || var5.window != var1) {
               return false;
            } else if (var5.blockedUntil > var2) {
               return true;
            } else {
               if (var5.blockedUntil > 0L) {
                  WINDOW_ATTEMPTS.remove(var0);
               }

               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static NavInteract.Result continueWindowOpening(IsoPlayer var0) {
      long var1 = System.currentTimeMillis();
      IsoWindow var3 = null;

      try {
         var3 = var0.get(OpenWindowState.WINDOW);
      } catch (Throwable var8) {
      }

      NavInteract.WindowAttempt var4;
      synchronized (WINDOW_ATTEMPTS) {
         var4 = WINDOW_ATTEMPTS.get(var0);
         if (var3 != null && (var4 == null || var4.window != var3)) {
            var4 = new NavInteract.WindowAttempt(var3, var1);
            WINDOW_ATTEMPTS.put(var0, var4);
         }

         if (var4 != null) {
            var4.observedOpenState = true;
         }
      }

      if (var3 == null || var3.getObjectIndex() == -1) {
         cancelWindowOpening(var0);
         if (var4 != null) {
            blockWindowAttempt(var0, var4.window, var1);
         }

         return NavInteract.Result.BLOCKED;
      } else if (var3.IsOpen()) {
         clearWindowAttempt(var0, var3);
         cancelWindowOpening(var0);
         return NavInteract.Result.OPENED;
      } else {
         String var10 = var0.getVariableString("StopAfterAnimLooped");
         if ("success".equalsIgnoreCase(var10)) {
            try {
               var3.ToggleWindow(var0);
            } catch (Throwable var7) {
            }

            if (var3.IsOpen()) {
               clearWindowAttempt(var0, var3);
               cancelWindowOpening(var0);
               return NavInteract.Result.OPENED;
            } else {
               cancelWindowOpening(var0);
               blockWindowAttempt(var0, var3, var1);
               return NavInteract.Result.BLOCKED;
            }
         } else if (var4 != null && var1 - var4.startedAt >= 4000L) {
            cancelWindowOpening(var0);
            blockWindowAttempt(var0, var3, var1);
            return NavInteract.Result.BLOCKED;
         } else {
            return NavInteract.Result.CLIMBING;
         }
      }
   }

   private static NavInteract.Result tryGarageDoor(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2, IsoObject var3) {
      try {
         if (CombatLocomotion.prepareDoor(var0, var3, var1, var2, isDoorOpen(var3))) {
            return NavInteract.Result.WAITING;
         }

         if (var3 instanceof IsoDoor) {
            IsoDoor var6 = (IsoDoor)var3;
            if (var6.IsOpen()) {
               observeOpenDoor(var0, var6, var1, var2);
               return NavInteract.Result.NONE;
            }

            if (NavGrid.garageDoorBlocked(var0, var1, var3)) {
               return NavInteract.Result.BLOCKED;
            }

            IsoDoor.toggleGarageDoor(var6, true);
            if (var6.IsOpen()) {
               rememberOpenedDoor(var0, var6, var1, var2);
               return CombatLocomotion.prepareDoor(var0, var6, var1, var2, true) ? NavInteract.Result.WAITING : NavInteract.Result.OPENED;
            }

            return NavInteract.Result.BLOCKED;
         }

         if (var3 instanceof IsoThumpable) {
            IsoThumpable var4 = (IsoThumpable)var3;
            if (var4.IsOpen()) {
               observeOpenDoor(var0, var4, var1, var2);
               return NavInteract.Result.NONE;
            }

            if (NavGrid.garageDoorBlocked(var0, var1, var3)) {
               return NavInteract.Result.BLOCKED;
            }

            IsoDoor.toggleGarageDoor(var4, true);
            if (var4.IsOpen()) {
               rememberOpenedDoor(var0, var4, var1, var2);
               return CombatLocomotion.prepareDoor(var0, var4, var1, var2, true) ? NavInteract.Result.WAITING : NavInteract.Result.OPENED;
            }

            return NavInteract.Result.BLOCKED;
         }
      } catch (Throwable var5) {
         return NavInteract.Result.BLOCKED;
      }

      return NavInteract.Result.NONE;
   }

   private static NavInteract.Result tryWindow(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2, IsoObject var3) {
      if (!NavGrid.isSafeWindowTraversal(var1, var2)) {
         return NavInteract.Result.BLOCKED;
      } else if (isWindowTemporarilyBlocked(var0, var3)) {
         return NavInteract.Result.BLOCKED;
      } else {
         try {
            if (var3 instanceof IsoWindow) {
               IsoWindow var10 = (IsoWindow)var3;
               if (!var10.canClimbThrough(var0) || var10.isSmashed() && !var10.isGlassRemoved()) {
                  if (NavGrid.windowEdgeCost(var0, var1, var2) == 65) {
                     long var5 = System.currentTimeMillis();
                     NavInteract.WindowAttempt var7 = windowAttempt(var0, var10, var5);
                     if (var7 != null) {
                        if (!var7.observedOpenState && var5 - var7.startedAt < 1500L) {
                           return NavInteract.Result.CLIMBING;
                        }

                        blockWindowAttempt(var0, var10, var5);
                        return NavInteract.Result.BLOCKED;
                     }

                     rememberWindowAttempt(var0, var10, var5);
                     var0.openWindow(var10);
                     return NavInteract.Result.CLIMBING;
                  }

                  return NavInteract.Result.NONE;
               }

               clearWindowAttempt(var0, var10);
               var0.climbThroughWindow(var10);
               return NavInteract.Result.CLIMBING;
            }

            if (var3 instanceof IsoThumpable) {
               IsoThumpable var9 = (IsoThumpable)var3;
               if (var9.canClimbThrough(var0)) {
                  var0.climbThroughWindow(var9);
                  return NavInteract.Result.CLIMBING;
               }

               return NavInteract.Result.NONE;
            }

            if (var3 instanceof IsoWindowFrame) {
               IsoWindowFrame var4 = (IsoWindowFrame)var3;
               if (var4.canClimbThrough(var0)) {
                  var0.climbThroughWindowFrame(var4);
                  return NavInteract.Result.CLIMBING;
               }
            }
         } catch (Exception var8) {
            return NavInteract.Result.NONE;
         }

         return NavInteract.Result.NONE;
      }
   }

   private static NavInteract.WindowAttempt windowAttempt(IsoPlayer var0, IsoWindow var1, long var2) {
      synchronized (WINDOW_ATTEMPTS) {
         NavInteract.WindowAttempt var5 = WINDOW_ATTEMPTS.get(var0);
         if (var5 == null || var5.window != var1) {
            return null;
         } else if (var5.blockedUntil > 0L && var5.blockedUntil <= var2) {
            WINDOW_ATTEMPTS.remove(var0);
            return null;
         } else {
            return var5;
         }
      }
   }

   private static void rememberWindowAttempt(IsoPlayer var0, IsoWindow var1, long var2) {
      synchronized (WINDOW_ATTEMPTS) {
         WINDOW_ATTEMPTS.put(var0, new NavInteract.WindowAttempt(var1, var2));
      }
   }

   private static void blockWindowAttempt(IsoPlayer var0, IsoWindow var1, long var2) {
      if (var0 != null && var1 != null) {
         synchronized (WINDOW_ATTEMPTS) {
            NavInteract.WindowAttempt var5 = WINDOW_ATTEMPTS.get(var0);
            if (var5 == null || var5.window != var1) {
               var5 = new NavInteract.WindowAttempt(var1, var2);
               WINDOW_ATTEMPTS.put(var0, var5);
            }

            var5.blockedUntil = var2 + 12000L;
         }
      }
   }

   private static void clearWindowAttempt(IsoPlayer var0, IsoWindow var1) {
      synchronized (WINDOW_ATTEMPTS) {
         NavInteract.WindowAttempt var3 = WINDOW_ATTEMPTS.get(var0);
         if (var3 != null && var3.window == var1) {
            WINDOW_ATTEMPTS.remove(var0);
         }
      }
   }

   private static void cancelWindowOpening(IsoPlayer var0) {
      try {
         var0.setVariable("bOpenWindow", false);
         var0.clearVariable("StopAfterAnimLooped");
      } catch (Throwable var3) {
      }

      try {
         if (var0.getCurrentState() == OpenWindowState.instance()) {
            var0.changeState(IdleState.instance());
         }
      } catch (Throwable var2) {
      }
   }

   private static IsoDirections directionOf(int var0, int var1) {
      if (var1 < 0) {
         return IsoDirections.N;
      } else if (var1 > 0) {
         return IsoDirections.S;
      } else if (var0 < 0) {
         return IsoDirections.W;
      } else {
         return var0 > 0 ? IsoDirections.E : null;
      }
   }

   private static final class DoorPassage {
      private final IsoObject door;
      private final int fromX;
      private final int fromY;
      private final int toX;
      private final int toY;
      private final int z;
      private final long openedAt;
      private final Map<IsoGameCharacter, NavInteract.DoorTraversal> traversals = new IdentityHashMap<>();
      private long lastCrossedAt;
      private int lastDestinationSide;
      private boolean anyCrossed;
      private boolean observedClosed;
      private IsoNPC lastNpcCrosser;

      private DoorPassage(IsoObject var1, int var2, int var3, int var4, int var5, int var6, long var7) {
         this.door = var1;
         this.fromX = var2;
         this.fromY = var3;
         this.toX = var4;
         this.toY = var5;
         this.z = var6;
         this.openedAt = var7;
      }

      private boolean matchesEdge(IsoGridSquare var1, IsoGridSquare var2) {
         if (var1 != null && var2 != null && var1.getZ() == this.z && var2.getZ() == this.z) {
            boolean var3 = var1.getX() == this.fromX && var1.getY() == this.fromY && var2.getX() == this.toX && var2.getY() == this.toY;
            boolean var4 = var1.getX() == this.toX && var1.getY() == this.toY && var2.getX() == this.fromX && var2.getY() == this.fromY;
            return var3 || var4;
         } else {
            return false;
         }
      }

      private float progress(IsoGameCharacter var1) {
         return NavInteract.passageProgress(var1.getX(), var1.getY(), this.fromX, this.fromY, this.toX, this.toY);
      }

      private float perpendicular(IsoGameCharacter var1) {
         float var2 = (this.fromX + this.toX + 1.0F) * 0.5F;
         float var3 = (this.fromY + this.toY + 1.0F) * 0.5F;
         return this.fromX != this.toX ? Math.abs(var1.getY() - var3) : Math.abs(var1.getX() - var2);
      }

      private float distanceSqToMidpoint(IsoGameCharacter var1) {
         float var2 = (this.fromX + this.toX + 1.0F) * 0.5F;
         float var3 = (this.fromY + this.toY + 1.0F) * 0.5F;
         float var4 = var1.getX() - var2;
         float var5 = var1.getY() - var3;
         return var4 * var4 + var5 * var5;
      }
   }

   private static final class DoorTraversal {
      private final int startSide;
      private float lastProgress;
      private int lastStableSide;
      private long lastRelevantAt;
      private long lastNearAt;
      private boolean explicitIntent;
      private boolean expectedFollower;
      private boolean crossed;

      private DoorTraversal(int var1, float var2, long var3) {
         this.startSide = var1;
         this.lastStableSide = var1;
         this.lastProgress = var2;
         this.lastRelevantAt = var3;
      }
   }

   private static final class PartyCrossing {
      private final IsoGameCharacter character;
      private final int sourceSide;

      private PartyCrossing(IsoGameCharacter var1, int var2) {
         this.character = var1;
         this.sourceSide = var2;
      }
   }

   public static enum Result {
      NONE,
      OPENED,
      WAITING,
      CLIMBING,
      BLOCKED;

      public boolean suppressesMovement() {
         return this == CLIMBING || this == BLOCKED || this == WAITING;
      }
   }

   private static final class TallFenceAttempt {
      final String edgeKey;
      final long blockedUntilMs;

      TallFenceAttempt(String var1, long var2) {
         this.edgeKey = var1;
         this.blockedUntilMs = var2;
      }
   }

   private static final class WindowAttempt {
      private final IsoWindow window;
      private final long startedAt;
      private boolean observedOpenState;
      private long blockedUntil;

      private WindowAttempt(IsoWindow var1, long var2) {
         this.window = var1;
         this.startedAt = var2;
      }
   }
}
