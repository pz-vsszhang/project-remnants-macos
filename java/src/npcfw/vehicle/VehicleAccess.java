package npcfw.vehicle;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.ai.bt.Blackboard;
import npcfw.ai.leaves.FollowLeaf;
import npcfw.core.IsoNPC;
import npcfw.core.NPCPositionGuard;
import npcfw.core.NPCPossession;
import npcfw.core.PlayerAIController;
import npcfw.debug.VehicleEntryDebug;
import npcfw.utils.NPCMovementUtil;
import org.joml.Vector3f;
import zombie.Lua.LuaEventManager;
import zombie.ai.State;
import zombie.ai.states.IdleState;
import zombie.ai.states.player.PlayerMovementState;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.physics.CarController;
import zombie.iso.IsoCell;
import zombie.iso.Vector2;
import zombie.pathfind.PathFindBehavior2;
import zombie.pathfind.VehiclePoly;
import zombie.scripting.objects.VehicleScript;
import zombie.scripting.objects.VehicleScript.Wheel;
import zombie.vehicles.BaseVehicle;

public final class VehicleAccess {
   private static final float VEHICLE_EGRESS_CONTACT_EPSILON_SQ = 0.0025000002F;
   private static final WeakHashMap<VehicleScript, VehicleAccess.VehicleGeometry> VEHICLE_GEOMETRY_CACHE = new WeakHashMap<>();
   private static final WeakHashMap<IsoPlayer, VehicleAccess.PassengerBinding> PASSENGER_BINDINGS = new WeakHashMap<>();
   private static final WeakHashMap<IsoPlayer, VehicleAccess.SeatReservation> VEHICLE_ENTRY_RESERVATIONS = new WeakHashMap<>();

   private VehicleAccess() {
   }

   public static Object getCurrentVehicle(IsoPlayer var0) {
      try {
         return var0.getVehicle();
      } catch (Throwable var2) {
         return null;
      }
   }

   public static boolean isInVehicle(IsoPlayer var0, Object var1) {
      Object var2 = getCurrentVehicle(var0);
      return var2 != null && (var1 == null || var2 == var1);
   }

   public static boolean reconcilePassengerPosition(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         Object var1 = getCurrentVehicle(var0);
         if (!(var1 instanceof BaseVehicle)) {
            PASSENGER_BINDINGS.remove(var0);
            return false;
         } else {
            BaseVehicle var2 = (BaseVehicle)var1;

            try {
               int var3 = var2.getSeat(var0);
               if (var3 < 0) {
                  VehicleAccess.PassengerBinding var4 = PASSENGER_BINDINGS.get(var0);
                  if (var4 == null
                     || var4.vehicle != var2
                     || var4.seat < 0
                     || !var2.isSeatInstalled(var4.seat)
                     || var2.getCharacter(var4.seat) != null
                     || !var2.enterRSync(var4.seat, var0, var2)) {
                     return false;
                  }

                  var3 = var4.seat;
               } else {
                  PASSENGER_BINDINGS.put(var0, new VehicleAccess.PassengerBinding(var2, var3));
               }

               Vector3f var6 = var2.getPassengerWorldPos(var3, new Vector3f());
               if (var6 == null) {
                  return false;
               } else if (!NPCPositionGuard.plausiblePassenger(var2.getX(), var2.getY(), var6.x, var6.y, var6.z)) {
                  return false;
               } else {
                  var0.setX(var6.x);
                  var0.setY(var6.y);
                  var0.setZ(var6.z);
                  var0.setCollidable(false);
                  return true;
               }
            } catch (Throwable var5) {
               return false;
            }
         }
      }
   }

   public static boolean isDriver(IsoPlayer var0, Object var1) {
      if (var0 != null && var1 instanceof BaseVehicle) {
         try {
            return ((BaseVehicle)var1).isDriver(var0);
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean canDrive(IsoPlayer var0) {
      if (var0 == null || var0.isDead()) {
         return false;
      } else if (var0.isLocalPlayer()) {
         return false;
      } else {
         Object var1 = getCurrentVehicle(var0);
         if (!(var1 instanceof BaseVehicle)) {
            return false;
         } else {
            BaseVehicle var2 = (BaseVehicle)var1;

            try {
               return var2.isDriver(var0) && var2.isOperational() && var2.getController() != null;
            } catch (Throwable var4) {
               return false;
            }
         }
      }
   }

   public static boolean tryStartEngine(IsoPlayer var0, Object var1) {
      if (var0 != null && var1 instanceof BaseVehicle) {
         BaseVehicle var2 = (BaseVehicle)var1;

         try {
            if (var2.isDriver(var0) && var2.isEngineWorking()) {
               boolean var3 = false;

               try {
                  var3 = var0.getInventory().haveThisKeyId(var2.getKeyId()) != null;
               } catch (Throwable var5) {
               }

               var2.tryStartEngine(var3);
               return true;
            } else {
               return false;
            }
         } catch (Throwable var6) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isEngineRunning(Object var0) {
      try {
         return var0 instanceof BaseVehicle && ((BaseVehicle)var0).isEngineRunning();
      } catch (Throwable var2) {
         return false;
      }
   }

   public static boolean isEngineStarted(Object var0) {
      try {
         return var0 instanceof BaseVehicle && ((BaseVehicle)var0).isEngineStarted();
      } catch (Throwable var2) {
         return false;
      }
   }

   public static float getVehicleX(Object var0) {
      return var0 instanceof BaseVehicle ? ((BaseVehicle)var0).getX() : callFloat(var0, "getX", 0.0F);
   }

   public static float getVehicleY(Object var0) {
      return var0 instanceof BaseVehicle ? ((BaseVehicle)var0).getY() : callFloat(var0, "getY", 0.0F);
   }

   public static float getVehicleZ(Object var0) {
      return var0 instanceof BaseVehicle ? ((BaseVehicle)var0).getZ() : callFloat(var0, "getZ", 0.0F);
   }

   public static float getSpeedKmh(Object var0) {
      try {
         return var0 instanceof BaseVehicle ? ((BaseVehicle)var0).getCurrentSpeedKmHour() : 0.0F;
      } catch (Throwable var2) {
         return 0.0F;
      }
   }

   public static float getMaxSpeedKmh(Object var0) {
      try {
         return var0 instanceof BaseVehicle ? ((BaseVehicle)var0).getMaxSpeed() : 30.0F;
      } catch (Throwable var2) {
         return 30.0F;
      }
   }

   public static boolean hasPart(Object var0, String var1) {
      if (var0 instanceof BaseVehicle && var1 != null) {
         try {
            return ((BaseVehicle)var0).getPartById(var1) != null;
         } catch (Throwable var3) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static boolean isTracked(Object var0) {
      return hasPart(var0, "Track_1");
   }

   public static boolean canPivotInPlace(Object var0) {
      return isTracked(var0) && hasPart(var0, "TankTransmission");
   }

   public static Vector3f getForwardVector(Object var0) {
      if (!(var0 instanceof BaseVehicle)) {
         return null;
      } else {
         try {
            Vector3f var1 = new Vector3f();
            ((BaseVehicle)var0).getForwardVector(var1);
            return var1;
         } catch (Throwable var2) {
            return null;
         }
      }
   }

   static VehicleAccess.VehicleGeometry getVehicleGeometry(Object var0) {
      float var1 = 0.55F;
      float var2 = 1.45F;
      float var3 = 1.35F;
      float var4 = -0.55F;
      float var5 = 0.3F;
      if (var0 instanceof BaseVehicle) {
         try {
            VehicleScript var6 = ((BaseVehicle)var0).getScript();
            if (var6 != null) {
               VehicleAccess.VehicleGeometry var7 = VEHICLE_GEOMETRY_CACHE.get(var6);
               if (var7 != null) {
                  return var7;
               }

               boolean var8 = isTracked(var0);
               Vector3f var9 = var6.getExtents();
               if (var9 != null) {
                  var1 = scriptHalfExtent(var9.x, 0.34F, var8 ? 2.1F : 1.35F);
                  var2 = scriptHalfExtent(var9.z, 0.8F, var8 ? 3.8F : 3.2F);
               }

               float var10 = 0.0F;
               float var11 = 0.0F;
               int var12 = 0;
               int var13 = 0;

               for (int var14 = 0; var14 < var6.getWheelCount(); var14++) {
                  Wheel var15 = var6.getWheel(var14);
                  if (var15 != null && var15.getOffset() != null) {
                     if (var15.front) {
                        var10 += var15.getOffset().z;
                        var12++;
                     } else {
                        var11 += var15.getOffset().z;
                        var13++;
                     }
                  }
               }

               if (var12 > 0 && var13 > 0) {
                  float var17 = var10 / var12;
                  float var19 = var11 / var13;
                  var3 = clamp(Math.abs(var17 - var19), 0.85F, 3.8F);
                  var4 = clamp(var19, -var2 * 0.85F, var2 * 0.25F);
               } else {
                  var3 = clamp(var2 * 0.62F, 0.85F, 3.8F);
                  var4 = -var3 * 0.42F;
               }

               var5 = clamp(Math.abs(var6.getSteeringClamp(0.0F)), 0.18F, 0.58F);
               VehicleAccess.VehicleGeometry var18 = new VehicleAccess.VehicleGeometry(var1, var2, var3, var4, var5);
               VEHICLE_GEOMETRY_CACHE.put(var6, var18);
               return var18;
            }
         } catch (Throwable var16) {
         }
      }

      return new VehicleAccess.VehicleGeometry(var1, var2, var3, var4, var5);
   }

   static float scriptHalfExtent(float var0, float var1, float var2) {
      return clamp(Math.abs(var0) * 0.5F, var1, var2);
   }

   public static boolean isPointLeftOfCenter(Object var0, float var1, float var2) {
      try {
         return var0 instanceof BaseVehicle && ((BaseVehicle)var0).isPointLeftOfCenter(var1, var2);
      } catch (Throwable var4) {
         return false;
      }
   }

   public static boolean isInvalidChunkAhead(Object var0) {
      try {
         return var0 instanceof BaseVehicle && ((BaseVehicle)var0).isInvalidChunkAhead();
      } catch (Throwable var2) {
         return false;
      }
   }

   public static void applyDriverControls(IsoPlayer var0, float var1, boolean var2, boolean var3, boolean var4) {
      if (var0 != null) {
         Object var5 = getCurrentVehicle(var0);
         if (var5 instanceof BaseVehicle) {
            BaseVehicle var6 = (BaseVehicle)var5;

            try {
               if (!var6.isDriver(var0)) {
                  return;
               }

               CarController var7 = var6.getController();
               if (var7 == null) {
                  return;
               }

               Object var8 = call(var7, "getClientControls");
               if (var8 == null) {
                  return;
               }

               setField(var8, "steering", clamp(var1, -1.0F, 1.0F));
               setField(var8, "forward", var2);
               setField(var8, "backward", var3);
               setField(var8, "brake", var4);
               setField(var8, "shift", false);
               if (var4) {
                  setField(var8, "wasUsingParkingBrakes", true);
               }
            } catch (Throwable var9) {
            }
         }
      }
   }

   public static void applyLongitudinalControl(IsoPlayer var0, float var1, boolean var2, boolean var3, boolean var4) {
      if (var0 != null) {
         Object var5 = getCurrentVehicle(var0);
         if (var5 instanceof BaseVehicle) {
            BaseVehicle var6 = (BaseVehicle)var5;

            try {
               if (!var6.isDriver(var0)) {
                  return;
               }

               CarController var7 = var6.getController();
               if (var7 == null) {
                  return;
               }

               Object var8 = call(var7, "getClientControls");
               if (var8 == null) {
                  return;
               }

               setField(var8, "steering", clamp(var1, -1.0F, 1.0F));
               if (var4) {
                  setField(var8, "forward", false);
                  setField(var8, "backward", false);
                  setField(var8, "brake", true);
               } else if (var2) {
                  setField(var8, "forward", true);
                  setField(var8, "backward", false);
                  setField(var8, "brake", false);
               } else if (var3) {
                  setField(var8, "forward", false);
                  setField(var8, "backward", true);
                  setField(var8, "brake", false);
               } else {
                  setField(var8, "forward", false);
                  setField(var8, "backward", false);
                  setField(var8, "brake", false);
               }

               setField(var8, "shift", false);
               if (var4) {
                  setField(var8, "wasUsingParkingBrakes", true);
               }
            } catch (Throwable var9) {
            }
         }
      }
   }

   public static void stopDriverControls(IsoPlayer var0, boolean var1) {
      if (var0 != null) {
         Object var2 = getCurrentVehicle(var0);
         if (var2 instanceof BaseVehicle) {
            try {
               BaseVehicle var3 = (BaseVehicle)var2;
               if (!var3.isDriver(var0)) {
                  return;
               }

               CarController var4 = var3.getController();
               if (var4 == null) {
                  return;
               }

               Object var5 = call(var4, "getClientControls");
               if (var5 == null) {
                  return;
               }

               setField(var5, "steering", 0.0F);
               setField(var5, "forward", false);
               setField(var5, "backward", false);
               setField(var5, "brake", false);
               setField(var5, "shift", false);
               setField(var5, "forceBrake", 0L);
               setField(var5, "wasUsingParkingBrakes", var1);
               if (var1) {
                  setField(var5, "brake", true);
               }
            } catch (Throwable var6) {
            }
         }
      }
   }

   public static synchronized void releaseReservations(IsoPlayer var0) {
      if (var0 != null) {
         VEHICLE_ENTRY_RESERVATIONS.remove(var0);
      }
   }

   public static synchronized boolean reserveFinalSeat(IsoPlayer var0, Object var1, int var2) {
      if (var0 != null && var1 != null && var2 >= 0 && isSeatAvailableForEntry(var0, var1, var2, null)) {
         VEHICLE_ENTRY_RESERVATIONS.put(var0, new VehicleAccess.SeatReservation(var1, var2));
         return true;
      } else {
         return false;
      }
   }

   public static int findAvailableSeat(IsoPlayer var0, Object var1, Set<Integer> var2) {
      if (var0 != null && var1 != null) {
         int var3 = callInt(var1, "getBestSeat", -1, var0);
         VehicleEntryDebug.log(
            "VehicleAccess",
            "findAvailableSeat start npc="
               + VehicleEntryDebug.character(var0)
               + " vehicle="
               + VehicleEntryDebug.vehicle(var1)
               + " preferred="
               + var3
               + " excluded="
               + var2
         );
         if (isSeatAvailableForEntry(var0, var1, var3, var2)) {
            VehicleEntryDebug.log("VehicleAccess", "findAvailableSeat usingPreferred npc=" + VehicleEntryDebug.character(var0) + " seat=" + var3);
            return var3;
         } else {
            int var4 = callInt(var1, "getMaxPassengers", 0);
            int var5 = -1;
            float var6 = Float.MAX_VALUE;

            for (int var7 = 0; var7 < var4; var7++) {
               if (isSeatAvailableForEntry(var0, var1, var7, var2)) {
                  float var8 = seatEntryScore(var0, var1, var7);
                  if (var8 < var6) {
                     var6 = var8;
                     var5 = var7;
                  }
               }
            }

            VehicleEntryDebug.log(
               "VehicleAccess", "findAvailableSeat result npc=" + VehicleEntryDebug.character(var0) + " seat=" + var5 + " score=" + var6 + " excluded=" + var2
            );
            return var5;
         }
      } else {
         return -1;
      }
   }

   public static int getMaxPassengers(Object var0) {
      return callInt(var0, "getMaxPassengers", 0);
   }

   public static boolean isSeatOccupied(Object var0, int var1) {
      return callBool(var0, "isSeatOccupied", false, var1) || call(var0, "getCharacter", var1) != null;
   }

   public static boolean requestVehicleEntry(IsoPlayer var0, Object var1, int var2) {
      VehicleEntryDebug.log(
         "VehicleAccess",
         "requestVehicleEntry npc="
            + VehicleEntryDebug.character(var0)
            + " vehicle="
            + VehicleEntryDebug.vehicle(var1)
            + " seat="
            + var2
            + " "
            + VehicleEntryDebug.pathState(var0)
      );
      if (var0 != null && var1 != null && var2 >= 0) {
         try {
            LuaEventManager.triggerEvent("OnNPCFWVehicleEnterRequested", var0, var1, (double)var2);
            VehicleEntryDebug.log(
               "VehicleAccess",
               "requestVehicleEntry eventTriggered npc=" + VehicleEntryDebug.character(var0) + " vehicle=" + VehicleEntryDebug.vehicle(var1) + " seat=" + var2
            );
            return true;
         } catch (Throwable var4) {
            VehicleEntryDebug.log(
               "VehicleAccess",
               "requestVehicleEntry eventFailed npc="
                  + VehicleEntryDebug.character(var0)
                  + " vehicle="
                  + VehicleEntryDebug.vehicle(var1)
                  + " seat="
                  + var2
                  + " error="
                  + VehicleEntryDebug.throwable(var4)
            );
            return false;
         }
      } else {
         VehicleEntryDebug.log(
            "VehicleAccess",
            "requestVehicleEntry rejected invalid npc=" + VehicleEntryDebug.character(var0) + " vehicle=" + VehicleEntryDebug.vehicle(var1) + " seat=" + var2
         );
         return false;
      }
   }

   public static boolean requestVehicleExit(IsoPlayer var0) {
      Object var1 = getCurrentVehicle(var0);
      VehicleEntryDebug.log(
         "VehicleAccess",
         "requestVehicleExit npc="
            + VehicleEntryDebug.character(var0)
            + " vehicle="
            + VehicleEntryDebug.vehicle(var1)
            + " cause="
            + VehicleEntryDebug.callSite()
            + " "
            + VehicleEntryDebug.pathState(var0)
      );
      if (var0 != null && var1 != null) {
         try {
            LuaEventManager.triggerEvent("OnNPCFWVehicleExitRequested", var0);
            VehicleEntryDebug.log(
               "VehicleAccess", "requestVehicleExit eventTriggered npc=" + VehicleEntryDebug.character(var0) + " vehicle=" + VehicleEntryDebug.vehicle(var1)
            );
            return true;
         } catch (Throwable var3) {
            VehicleEntryDebug.log(
               "VehicleAccess",
               "requestVehicleExit eventFailed npc="
                  + VehicleEntryDebug.character(var0)
                  + " vehicle="
                  + VehicleEntryDebug.vehicle(var1)
                  + " error="
                  + VehicleEntryDebug.throwable(var3)
            );
            return false;
         }
      } else {
         VehicleEntryDebug.log(
            "VehicleAccess",
            "requestVehicleExit rejected missing state npc=" + VehicleEntryDebug.character(var0) + " vehicle=" + VehicleEntryDebug.vehicle(var1)
         );
         return false;
      }
   }

   public static void onNativeOutsidePosition(IsoGameCharacter var0, Object var1, String var2) {
      if (var0 instanceof IsoPlayer && "outside".equals(var2)) {
         IsoPlayer var3 = (IsoPlayer)var0;
         Blackboard var4 = null;
         if (var3 instanceof IsoNPC && !((IsoNPC)var3).isPossessed()) {
            var4 = ((IsoNPC)var3).getBlackboard();
         } else {
            if (!NPCPossession.isAIControlledOriginal(var3)) {
               return;
            }

            PlayerAIController var5 = NPCPossession.getOriginalPlayerAI();
            if (var5 != null) {
               var4 = var5.getBlackboard();
            }
         }

         if (getCurrentVehicle(var3) == null) {
            clearVehicleTransitionState(var3);
            if (var4 != null) {
               FollowLeaf.resetAfterVehicleExit(var3, var4, var1);
            }
         }
      }
   }

   public static boolean isStopped(Object var0) {
      return var0 == null || callBool(var0, "isStopped", true);
   }

   public static boolean lineIntersectsVehicle(float var0, float var1, float var2, float var3, int var4, Object var5) {
      try {
         IsoCell var6 = IsoCell.getInstance();
         if (var6 == null || var6.getVehicles() == null) {
            return false;
         }

         for (BaseVehicle var8 : var6.getVehicles()) {
            if (var8 != null && var8 != var5 && (int)Math.floor(var8.getZ()) == var4) {
               VehiclePoly var9 = var8.getPolyPlusRadius();
               if (var9 != null && segmentIntersectsPoly(var0, var1, var2, var3, var9) && !isVehicleEgressSegment(var0, var1, var2, var3, var9)) {
                  return true;
               }
            }
         }
      } catch (Throwable var10) {
      }

      return false;
   }

   public static Vector2 steerOutOfVehicleContact(IsoPlayer var0, Vector2 var1, boolean var2) {
      if (var0 != null && var1 != null && var0.getVehicle() == null) {
         try {
            boolean var3 = var0.isCollidedWithVehicle();
            if (!var3 && !var2) {
               return null;
            } else {
               IsoCell var4 = IsoCell.getInstance();
               if (var4 != null && var4.getVehicles() != null) {
                  BaseVehicle var5 = null;
                  VehiclePoly var6 = null;
                  Vector2 var7 = new Vector2();
                  Vector2 var8 = new Vector2();
                  float var9 = Float.MAX_VALUE;
                  boolean var10 = false;
                  int var11 = (int)Math.floor(var0.getZ());

                  for (BaseVehicle var13 : var4.getVehicles()) {
                     if (var13 != null && (int)Math.floor(var13.getZ()) == var11) {
                        VehiclePoly var14 = var13.getPolyPlusRadius();
                        if (var14 != null) {
                           float var15 = closestPointOnPoly(var0.getX(), var0.getY(), var14, var8);
                           boolean var16 = var14.containsPoint(var0.getX(), var0.getY());
                           if ((var16 || var3 && !(var15 > 0.0025000002F)) && (var5 == null || var16 && !var10 || var16 == var10 && var15 < var9)) {
                              var5 = var13;
                              var6 = var14;
                              var7.x = var8.x;
                              var7.y = var8.y;
                              var9 = var15;
                              var10 = var16;
                           }
                        }
                     }
                  }

                  if (var5 == null) {
                     return null;
                  } else {
                     float var18 = var10 ? var7.x - var0.getX() : var0.getX() - var7.x;
                     float var19 = var10 ? var7.y - var0.getY() : var0.getY() - var7.y;
                     if (var18 * var18 + var19 * var19 < 1.0E-6F) {
                        var18 = var0.getX() - (var6.x1 + var6.x2 + var6.x3 + var6.x4) * 0.25F;
                        var19 = var0.getY() - (var6.y1 + var6.y2 + var6.y3 + var6.y4) * 0.25F;
                     }

                     int var20 = ((System.identityHashCode(var0) ^ System.identityHashCode(var5)) & 1) == 0 ? 1 : -1;
                     return vehicleContactEscapeDirection(var1.x, var1.y, var18, var19, var20);
                  }
               } else {
                  return null;
               }
            }
         } catch (Throwable var17) {
            return null;
         }
      } else {
         return null;
      }
   }

   static Vector2 vehicleContactEscapeDirection(float var0, float var1, float var2, float var3, int var4) {
      float var5 = (float)Math.sqrt(var0 * var0 + var1 * var1);
      float var6 = (float)Math.sqrt(var2 * var2 + var3 * var3);
      if (!(var5 < 1.0E-6F) && !(var6 < 1.0E-6F)) {
         var0 /= var5;
         var1 /= var5;
         var2 /= var6;
         var3 /= var6;
         float var7 = var0 * var2 + var1 * var3;
         if (var7 >= 0.35F) {
            return new Vector2(var0, var1);
         } else {
            float var8 = var0 - var2 * var7;
            float var9 = var1 - var3 * var7;
            float var10 = (float)Math.sqrt(var8 * var8 + var9 * var9);
            if (var10 < 0.05F) {
               var8 = -var3 * var4;
               var9 = var2 * var4;
            } else {
               var8 /= var10;
               var9 /= var10;
            }

            return new Vector2(var2 * 0.6F + var8 * 0.8F, var3 * 0.6F + var9 * 0.8F);
         }
      } else {
         return null;
      }
   }

   static boolean isVehicleEgressSegment(float var0, float var1, float var2, float var3, VehiclePoly var4) {
      if (var4 == null) {
         return false;
      } else {
         float var5 = var2 - var0;
         float var6 = var3 - var1;
         if (var5 * var5 + var6 * var6 < 1.0E-6F) {
            return false;
         } else {
            Vector2 var7 = new Vector2();
            float var8 = closestPointOnPoly(var0, var1, var4, var7);
            boolean var9 = var4.containsPoint(var0, var1);
            if (!var9 && var8 > 0.0025000002F) {
               return false;
            } else {
               float var10 = var9 ? var7.x - var0 : var0 - var7.x;
               float var11 = var9 ? var7.y - var1 : var1 - var7.y;
               if (var10 * var10 + var11 * var11 < 1.0E-6F) {
                  float var12 = (var4.x1 + var4.x2 + var4.x3 + var4.x4) * 0.25F;
                  float var13 = (var4.y1 + var4.y2 + var4.y3 + var4.y4) * 0.25F;
                  var10 = var0 - var12;
                  var11 = var1 - var13;
               }

               return var5 * var10 + var6 * var11 > 0.0F;
            }
         }
      }
   }

   public static BaseVehicle findVehicleEgress(float var0, float var1, float var2, float var3, int var4, Object var5) {
      try {
         IsoCell var6 = IsoCell.getInstance();
         if (var6 == null || var6.getVehicles() == null) {
            return null;
         }

         for (BaseVehicle var8 : var6.getVehicles()) {
            if (var8 != null
               && var8 != var5
               && (int)Math.floor(var8.getZ()) == var4
               && isVehicleEgressSegment(var0, var1, var2, var3, var8.getPolyPlusRadius())) {
               return var8;
            }
         }
      } catch (Throwable var9) {
      }

      return null;
   }

   static boolean segmentIntersectsPoly(float var0, float var1, float var2, float var3, VehiclePoly var4) {
      return !var4.containsPoint(var0, var1) && !var4.containsPoint(var2, var3)
         ? segmentsIntersect(var0, var1, var2, var3, var4.x1, var4.y1, var4.x2, var4.y2)
            || segmentsIntersect(var0, var1, var2, var3, var4.x2, var4.y2, var4.x3, var4.y3)
            || segmentsIntersect(var0, var1, var2, var3, var4.x3, var4.y3, var4.x4, var4.y4)
            || segmentsIntersect(var0, var1, var2, var3, var4.x4, var4.y4, var4.x1, var4.y1)
         : true;
   }

   private static boolean segmentsIntersect(float var0, float var1, float var2, float var3, float var4, float var5, float var6, float var7) {
      float var8 = cross(var0, var1, var2, var3, var4, var5);
      float var9 = cross(var0, var1, var2, var3, var6, var7);
      float var10 = cross(var4, var5, var6, var7, var0, var1);
      float var11 = cross(var4, var5, var6, var7, var2, var3);
      if (var8 * var9 < 0.0F && var10 * var11 < 0.0F) {
         return true;
      } else if (Math.abs(var8) < 1.0E-4F && onSegment(var0, var1, var2, var3, var4, var5)) {
         return true;
      } else if (Math.abs(var9) < 1.0E-4F && onSegment(var0, var1, var2, var3, var6, var7)) {
         return true;
      } else {
         return Math.abs(var10) < 1.0E-4F && onSegment(var4, var5, var6, var7, var0, var1)
            ? true
            : Math.abs(var11) < 1.0E-4F && onSegment(var4, var5, var6, var7, var2, var3);
      }
   }

   private static float cross(float var0, float var1, float var2, float var3, float var4, float var5) {
      return (var2 - var0) * (var5 - var1) - (var3 - var1) * (var4 - var0);
   }

   private static boolean onSegment(float var0, float var1, float var2, float var3, float var4, float var5) {
      return var4 >= Math.min(var0, var2) - 1.0E-4F
         && var4 <= Math.max(var0, var2) + 1.0E-4F
         && var5 >= Math.min(var1, var3) - 1.0E-4F
         && var5 <= Math.max(var1, var3) + 1.0E-4F;
   }

   private static float closestPointOnPoly(float var0, float var1, VehiclePoly var2, Vector2 var3) {
      float var4 = Float.MAX_VALUE;

      for (int var5 = 0; var5 < 4; var5++) {
         float var6;
         float var7;
         float var8;
         float var9;
         if (var5 == 0) {
            var6 = var2.x1;
            var7 = var2.y1;
            var8 = var2.x2;
            var9 = var2.y2;
         } else if (var5 == 1) {
            var6 = var2.x2;
            var7 = var2.y2;
            var8 = var2.x3;
            var9 = var2.y3;
         } else if (var5 == 2) {
            var6 = var2.x3;
            var7 = var2.y3;
            var8 = var2.x4;
            var9 = var2.y4;
         } else {
            var6 = var2.x4;
            var7 = var2.y4;
            var8 = var2.x1;
            var9 = var2.y1;
         }

         float var10 = var8 - var6;
         float var11 = var9 - var7;
         float var12 = var10 * var10 + var11 * var11;
         float var13 = var12 > 1.0E-6F ? ((var0 - var6) * var10 + (var1 - var7) * var11) / var12 : 0.0F;
         var13 = Math.max(0.0F, Math.min(1.0F, var13));
         float var14 = var6 + var10 * var13;
         float var15 = var7 + var11 * var13;
         float var16 = var0 - var14;
         float var17 = var1 - var15;
         float var18 = var16 * var16 + var17 * var17;
         if (var18 < var4) {
            var4 = var18;
            var3.x = var14;
            var3.y = var15;
         }
      }

      return var4;
   }

   public static boolean corridorIntersectsVehicle(float var0, float var1, float var2, float var3, int var4, Object var5, float var6) {
      Object var7 = var5 != null ? var5 : findVehicleEgress(var0, var1, var2, var3, var4, null);
      if (lineIntersectsVehicle(var0, var1, var2, var3, var4, var7)) {
         return true;
      } else if (var6 <= 0.0F) {
         return false;
      } else {
         float var8 = var2 - var0;
         float var9 = var3 - var1;
         float var10 = (float)Math.sqrt(var8 * var8 + var9 * var9);
         if (var10 < 0.001F) {
            return false;
         } else {
            float var11 = -var9 / var10 * var6;
            float var12 = var8 / var10 * var6;
            return lineIntersectsVehicle(var0 + var11, var1 + var12, var2 + var11, var3 + var12, var4, var7)
               || lineIntersectsVehicle(var0 - var11, var1 - var12, var2 - var11, var3 - var12, var4, var7);
         }
      }
   }

   public static void clearTimedActions(IsoPlayer var0) {
      if (var0 != null) {
         VehicleEntryDebug.log("VehicleAccess", "clearTimedActions npc=" + VehicleEntryDebug.character(var0) + " " + VehicleEntryDebug.pathState(var0));

         try {
            LuaEventManager.triggerEvent("OnNPCFWVehicleActionCancelRequested", var0);
         } catch (Throwable var3) {
            VehicleEntryDebug.log(
               "VehicleAccess", "clearTimedActions cancelEventFailed npc=" + VehicleEntryDebug.character(var0) + " error=" + VehicleEntryDebug.throwable(var3)
            );
         }

         try {
            call(var0, "StopAllActionQueue");
         } catch (Throwable var2) {
         }
      }
   }

   public static void cancelPath(IsoPlayer var0) {
      if (var0 != null) {
         VehicleEntryDebug.log("VehicleAccess", "cancelPath npc=" + VehicleEntryDebug.character(var0) + " " + VehicleEntryDebug.pathState(var0));

         try {
            PathFindBehavior2 var1 = var0.getPathFindBehavior2();
            if (var1 != null) {
               var1.cancel();
            }

            var0.setPath2(null);
         } catch (Throwable var2) {
         }
      }
   }

   public static int getSeat(Object var0, IsoPlayer var1) {
      int var2 = callInt(var0, "getSeat", -1, var1);
      if (var2 >= 0 && var0 instanceof BaseVehicle && var1 != null) {
         PASSENGER_BINDINGS.put(var1, new VehicleAccess.PassengerBinding((BaseVehicle)var0, var2));
      }

      return var2;
   }

   public static boolean swapSeats(IsoPlayer var0, IsoPlayer var1) {
      if (var0 == null || var1 == null || var0 == var1) {
         return false;
      } else if (!var0.isDead() && !var1.isDead()) {
         Object var2 = getCurrentVehicle(var0);
         if (var2 == null || getCurrentVehicle(var1) != var2) {
            return false;
         } else if (!isStopped(var2)) {
            return false;
         } else {
            int var3 = getSeat(var2, var0);
            int var4 = getSeat(var2, var1);
            if (var3 < 0 || var4 < 0 || var3 == var4) {
               return false;
            } else if (!callBool(var2, "isSeatInstalled", true, var3) || !callBool(var2, "isSeatInstalled", true, var4)) {
               return false;
            } else if (callBool(var2, "canSwitchSeat", false, var3, var4) && callBool(var2, "canSwitchSeat", false, var4, var3)) {
               clearTimedActions(var0);
               clearTimedActions(var1);
               NPCMovementUtil.stopMovement(var0, true);
               NPCMovementUtil.stopMovement(var1, true);
               call(var2, "clearPassenger", var3);
               call(var2, "clearPassenger", var4);
               boolean var5 = placePassenger(var2, var4, var0);
               boolean var6 = placePassenger(var2, var3, var1);
               if (var5 && var6) {
                  finishSeatChange(var2, var4, var0);
                  finishSeatChange(var2, var3, var1);
                  return getSeat(var2, var0) == var4 && getSeat(var2, var1) == var3;
               } else {
                  call(var2, "clearPassenger", var3);
                  call(var2, "clearPassenger", var4);
                  placePassenger(var2, var3, var0);
                  placePassenger(var2, var4, var1);
                  return false;
               }
            } else {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static boolean exitVehicle(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         Object var1 = getCurrentVehicle(var0);
         if (var1 == null) {
            return true;
         } else if (!isStopped(var1)) {
            return false;
         } else {
            int var2 = getSeat(var1, var0);
            if (var2 < 0) {
               return false;
            } else {
               clearTimedActions(var0);
               Object var3 = getCurrentVehicle(var0);
               if (var3 != null && var3 != var1) {
                  return false;
               } else {
                  NPCMovementUtil.stopMovement(var0, true);
                  if (var3 != null) {
                     call(var1, "exit", var0);
                  }

                  if (getCurrentVehicle(var0) != null) {
                     return false;
                  } else {
                     call(var1, "setCharacterPosition", var0, var2, "outside");
                     call(var0, "PlayAnim", "Idle");

                     try {
                        LuaEventManager.triggerEvent("OnExitVehicle", var0);
                     } catch (Throwable var5) {
                     }

                     call(var1, "updateHasExtendOffsetForExitEnd", var0);
                     clearVehicleTransitionState(var0);
                     return true;
                  }
               }
            }
         }
      }
   }

   public static boolean hasTimedActions(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return var0.getCharacterActions() != null && !var0.getCharacterActions().isEmpty();
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   public static boolean isVehicleTransitionActive(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         try {
            return var0.getVariableBoolean("bEnteringVehicle") || var0.getVariableBoolean("bExitingVehicle");
         } catch (Throwable var2) {
            return false;
         }
      }
   }

   private static void clearVehicleTransitionState(IsoPlayer var0) {
      if (var0 != null) {
         NPCMovementUtil.stopMovement(var0, true);
         clearPostExitMovementLocks(var0);
      }
   }

   private static void clearPostExitMovementLocks(IsoPlayer var0) {
      if (var0 != null) {
         try {
            var0.setBlockMovement(false);
         } catch (Throwable var28) {
         }

         try {
            var0.setIgnoreMovement(false);
         } catch (Throwable var27) {
         }

         try {
            var0.setCollidable(true);
         } catch (Throwable var26) {
         }

         try {
            var0.setVehicle4TestCollision(null);
         } catch (Throwable var25) {
         }

         try {
            var0.setVehicleCollision(false);
         } catch (Throwable var24) {
         }

         try {
            var0.setCollidedThisFrame(false);
         } catch (Throwable var23) {
         }

         try {
            var0.setCollidedWithDoor(false);
         } catch (Throwable var22) {
         }

         try {
            var0.setCollidedObject(null);
         } catch (Throwable var21) {
         }

         try {
            var0.setCollidedE(false);
         } catch (Throwable var20) {
         }

         try {
            var0.setCollidedN(false);
         } catch (Throwable var19) {
         }

         try {
            var0.setCollidedS(false);
         } catch (Throwable var18) {
         }

         try {
            var0.setCollidedW(false);
         } catch (Throwable var17) {
         }

         try {
            var0.setLastCollidedN(false);
         } catch (Throwable var16) {
         }

         try {
            var0.setLastCollidedW(false);
         } catch (Throwable var15) {
         }

         try {
            var0.setPathing(false);
         } catch (Throwable var14) {
         }

         try {
            var0.setDeferredMovementEnabled(true);
         } catch (Throwable var13) {
         }

         try {
            var0.clearVariable("bEnteringVehicle");
         } catch (Throwable var12) {
         }

         try {
            var0.clearVariable("EnterAnimationFinished");
         } catch (Throwable var11) {
         }

         try {
            var0.clearVariable("bExitingVehicle");
         } catch (Throwable var10) {
         }

         try {
            var0.clearVariable("ExitAnimationFinished");
         } catch (Throwable var9) {
         }

         try {
            var0.clearVariable("bSwitchingSeat");
         } catch (Throwable var8) {
         }

         try {
            var0.clearVariable("SwitchSeatAnimationFinished");
         } catch (Throwable var7) {
         }

         try {
            Vector2 var1 = var0.getForwardDirection();
            if (var1 != null && (!Float.isFinite(var1.x) || !Float.isFinite(var1.y) || var1.getLengthSquared() <= 1.0E-6F)) {
               float var2 = var0.getDirectionAngleRadians();
               if (!Float.isFinite(var2)) {
                  var2 = 0.0F;
               }

               var1.set((float)Math.cos(var2), (float)Math.sin(var2));
            }
         } catch (Throwable var29) {
         }

         try {
            var0.checkActionGroup();
         } catch (Throwable var6) {
         }

         try {
            var0.setCurrentSquareFromPosition();
         } catch (Throwable var5) {
         }

         try {
            var0.setMovingSquareNow();
         } catch (Throwable var4) {
         }

         try {
            var0.ensureOnTile();
         } catch (Throwable var3) {
         }
      }
   }

   public static boolean recoverPostExitMovement(IsoPlayer var0) {
      if (var0 != null && getCurrentVehicle(var0) == null && !hasTimedActions(var0)) {
         try {
            State var1 = var0.getCurrentState();
            if (var1 != IdleState.instance() && var1 != PlayerMovementState.instance()) {
               return true;
            }
         } catch (Throwable var3) {
            return true;
         }

         clearPostExitMovementLocks(var0);

         try {
            if (var0.getCurrentState() == IdleState.instance()) {
               var0.changeState(PlayerMovementState.instance());
            }
         } catch (Throwable var2) {
         }

         return true;
      } else {
         return false;
      }
   }

   private static boolean placePassenger(Object var0, int var1, IsoPlayer var2) {
      return var0 != null && var2 != null && var1 >= 0 ? callBool(var0, "enterRSync", false, var1, var2, var0) : false;
   }

   private static void finishSeatChange(Object var0, int var1, IsoPlayer var2) {
      if (var0 != null && var2 != null && var1 >= 0) {
         call(var0, "setCharacterPosition", var2, var1, "inside");
         call(var0, "transmitCharacterPosition", var1, "inside");
         call(var0, "playPassengerAnim", var1, "idle");
         if (call(var0, "getDriver") == null) {
            call(var0, "onHornStop");
         }

         try {
            LuaEventManager.triggerEvent("OnSwitchVehicleSeat", var2);
         } catch (Throwable var4) {
         }
      }
   }

   private static boolean isSeatAvailableForEntry(IsoPlayer var0, Object var1, int var2, Set<Integer> var3) {
      if (var1 == null || var2 < 0) {
         return false;
      } else if (var3 != null && var3.contains(var2)) {
         return false;
      } else if (isSeatReservedByOther(var0, var1, var2)) {
         return false;
      } else if (!callBool(var1, "isSeatInstalled", true, var2)) {
         return false;
      } else if (call(var1, "getCharacter", var2) != null) {
         return false;
      } else if (callBool(var1, "isSeatOccupied", false, var2)) {
         return false;
      } else {
         try {
            if (IsoPlayer.players != null) {
               for (IsoPlayer var7 : IsoPlayer.players) {
                  if (var7 != null && var7 != var0 && getCurrentVehicle(var7) == var1 && getSeat(var1, var7) == var2) {
                     return false;
                  }
               }
            }
         } catch (Throwable var8) {
         }

         return true;
      }
   }

   private static synchronized boolean isSeatReservedByOther(IsoPlayer var0, Object var1, int var2) {
      for (Entry var4 : VEHICLE_ENTRY_RESERVATIONS.entrySet()) {
         VehicleAccess.SeatReservation var5 = (VehicleAccess.SeatReservation)var4.getValue();
         if (var4.getKey() != var0 && var5 != null && var5.vehicle == var1 && var5.seat == var2) {
            return true;
         }
      }

      return false;
   }

   private static float seatEntryScore(IsoPlayer var0, Object var1, int var2) {
      Vector3f var3 = getPassengerPosition(var1, var2, "outside");
      if (var3 == null) {
         float var6 = getVehicleX(var1) - var0.getX();
         float var7 = getVehicleY(var1) - var0.getY();
         return var6 * var6 + var7 * var7 + var2 * 0.01F + 8.0F;
      } else {
         float var4 = var3.x - var0.getX();
         float var5 = var3.y - var0.getY();
         return var4 * var4 + var5 * var5 + var2 * 0.01F;
      }
   }

   public static Vector3f getPassengerOutsidePosition(Object var0, int var1) {
      return getPassengerPosition(var0, var1, "outside");
   }

   public static Vector3f getVehicleEntryStagingPosition(IsoPlayer var0, Object var1, int var2) {
      Vector3f var3 = getPassengerOutsidePosition(var1, var2);
      if (var3 == null) {
         return null;
      } else {
         float var4 = var3.x - getVehicleX(var1);
         float var5 = var3.y - getVehicleY(var1);
         float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
         if (var6 <= 0.05F && var0 != null) {
            var4 = var0.getX() - getVehicleX(var1);
            var5 = var0.getY() - getVehicleY(var1);
            var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
         }

         if (var6 > 0.05F) {
            var3.x += var4 / var6 * 0.75F;
            var3.y += var5 / var6 * 0.75F;
         }

         return var3;
      }
   }

   public static Vector3f getVehicleCatchupPosition(IsoPlayer var0, Object var1) {
      if (var0 != null && var1 != null) {
         float var2 = getVehicleX(var1);
         float var3 = getVehicleY(var1);
         float var4 = var0.getX() - var2;
         float var5 = var0.getY() - var3;
         float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
         if (var6 <= 0.05F) {
            var4 = 1.0F;
            var5 = 0.0F;
            var6 = 1.0F;
         }

         VehicleAccess.VehicleGeometry var7 = getVehicleGeometry(var1);
         float var8 = Math.max(var7.halfWidth, var7.halfLength) + 0.9F;
         return new Vector3f(var2 + var4 / var6 * var8, var3 + var5 / var6 * var8, getVehicleZ(var1));
      } else {
         return null;
      }
   }

   private static Vector3f getPassengerPosition(Object var0, int var1, String var2) {
      if (var0 != null && var1 >= 0 && var2 != null) {
         try {
            Object var3 = call(var0, "getPassengerPosition", var1, var2);
            if (var3 == null) {
               return null;
            }

            Vector3f var4 = new Vector3f();
            Object var5 = call(var0, "getPassengerPositionWorldPos", var3, var4);
            if (var5 instanceof Vector3f) {
               return (Vector3f)var5;
            }

            if (Math.abs(var4.x) > 0.001F || Math.abs(var4.y) > 0.001F || Math.abs(var4.z) > 0.001F) {
               return var4;
            }

            Object var6 = call(var3, "getOffset");
            if (var6 != null) {
               Vector3f var7 = new Vector3f();
               Object var8 = call(var0, "getWorldPos", var6, var7);
               if (var8 instanceof Vector3f) {
                  return (Vector3f)var8;
               }

               return var7;
            }
         } catch (Throwable var9) {
         }

         return null;
      } else {
         return null;
      }
   }

   private static boolean callBool(Object var0, String var1, boolean var2, Object... var3) {
      Object var4 = call(var0, var1, var3);
      return var4 instanceof Boolean ? (Boolean)var4 : var2;
   }

   private static int callInt(Object var0, String var1, int var2, Object... var3) {
      Object var4 = call(var0, var1, var3);
      return var4 instanceof Number ? ((Number)var4).intValue() : var2;
   }

   private static float callFloat(Object var0, String var1, float var2, Object... var3) {
      Object var4 = call(var0, var1, var3);
      return var4 instanceof Number ? ((Number)var4).floatValue() : var2;
   }

   private static Object call(Object var0, String var1, Object... var2) {
      if (var0 != null && var1 != null) {
         Method var3 = findMethod(var0.getClass(), var1, var2);
         if (var3 == null) {
            return null;
         } else {
            try {
               return var3.invoke(var0, var2);
            } catch (Throwable var5) {
               return null;
            }
         }
      } else {
         return null;
      }
   }

   private static void setField(Object var0, String var1, Object var2) {
      if (var0 != null && var1 != null) {
         Class var3 = var0.getClass();

         while (var3 != null) {
            try {
               Field var4 = var3.getDeclaredField(var1);
               var4.setAccessible(true);
               var4.set(var0, var2);
               return;
            } catch (NoSuchFieldException var5) {
               var3 = var3.getSuperclass();
            } catch (Throwable var6) {
               return;
            }
         }
      }
   }

   private static Method findMethod(Class<?> var0, String var1, Object[] var2) {
      Method[] var3 = var0.getMethods();

      for (Method var7 : var3) {
         if (var7.getName().equals(var1)) {
            Class[] var8 = var7.getParameterTypes();
            if (var8.length == var2.length && compatible(var8, var2)) {
               return var7;
            }
         }
      }

      return null;
   }

   private static boolean compatible(Class<?>[] var0, Object[] var1) {
      for (int var2 = 0; var2 < var0.length; var2++) {
         if (var1[var2] == null) {
            if (var0[var2].isPrimitive()) {
               return false;
            }
         } else {
            Class var3 = wrap(var0[var2]);
            Class var4 = var1[var2].getClass();
            if (!var3.isAssignableFrom(var4)) {
               return false;
            }
         }
      }

      return true;
   }

   private static Class<?> wrap(Class<?> var0) {
      if (!var0.isPrimitive()) {
         return var0;
      } else if (var0 == boolean.class) {
         return Boolean.class;
      } else if (var0 == byte.class) {
         return Byte.class;
      } else if (var0 == short.class) {
         return Short.class;
      } else if (var0 == int.class) {
         return Integer.class;
      } else if (var0 == long.class) {
         return Long.class;
      } else if (var0 == float.class) {
         return Float.class;
      } else if (var0 == double.class) {
         return Double.class;
      } else {
         return var0 == char.class ? Character.class : var0;
      }
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static final class PassengerBinding {
      final BaseVehicle vehicle;
      final int seat;

      PassengerBinding(BaseVehicle var1, int var2) {
         this.vehicle = var1;
         this.seat = var2;
      }
   }

   private static final class SeatReservation {
      final Object vehicle;
      final int seat;

      SeatReservation(Object var1, int var2) {
         this.vehicle = var1;
         this.seat = var2;
      }
   }

   static final class VehicleGeometry {
      final float halfWidth;
      final float halfLength;
      final float wheelbase;
      final float rearAxleOffset;
      final float maxSteeringAngle;
      final float minimumTurnRadius;
      final float sweptHalfWidth;

      VehicleGeometry(float var1, float var2, float var3, float var4, float var5) {
         this.halfWidth = var1;
         this.halfLength = var2;
         this.wheelbase = var3;
         this.rearAxleOffset = var4;
         this.maxSteeringAngle = var5;
         this.minimumTurnRadius = VehicleAccess.clamp(var3 / Math.max(0.16F, (float)Math.tan(var5)), 2.6F, 8.5F);
         float var6 = Math.max(0.0F, var2 - var3 * 0.5F) * 0.18F;
         this.sweptHalfWidth = VehicleAccess.clamp(var1 + 0.18F + Math.min(0.55F, var6), 0.72F, 2.3F);
      }
   }
}
