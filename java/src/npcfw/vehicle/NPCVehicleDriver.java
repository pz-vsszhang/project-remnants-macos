package npcfw.vehicle;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCPositionGuard;
import npcfw.data.NPCData;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.physics.WorldSimulation;
import zombie.debug.DebugLog;
import zombie.iso.IsoChunk;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;
import zombie.vehicles.BaseVehicle;
import zombie.vehicles.VehicleIDMap;
import zombie.vehicles.VehiclePart;
import zombie.vehicles.VirtualVehicleManager;

public final class NPCVehicleDriver {
   private static final float ARRIVAL_RADIUS = 4.0F;
   private static final float DEPARTURE_JOIN_RADIUS = 2.5F;
   private static final float LOCAL_DIRECT_RADIUS = 48.0F;
   private static final int INITIAL_DETOUR_SEARCH_STATES = 12000;
   private static final String[] DETOUR_STAGES = new String[]{"join", "near", "far"};
   private static final float STOPPED_SPEED = 1.5F;
   private static final float MIN_TARGET_DIST = 0.35F;
   private static final float REPLAN_OFF_ROUTE_DIST = 12.0F;
   private static final float STUCK_SPEED_KMH = 1.1F;
   private static final long ENGINE_RETRY_MS = 1200L;
   private static final long STUCK_AFTER_MS = 1800L;
   private static final long REPLAN_COOLDOWN_MS = 3500L;
   private static final long BLOCKAGE_REPLAN_CONFIRM_MS = 450L;
   private static final long BLOCKAGE_REPLAN_COOLDOWN_MS = 1100L;
   private static final long STATIC_STOP_HOLD_MS = 700L;
   private static final long SEMANTIC_HANDOFF_COOLDOWN_MS = 350L;
   private static final long SEMANTIC_UPGRADE_RETRY_MS = 2000L;
   private static final float ROUTE_UPGRADE_MAX_YAW_RAD_PER_SEC = (float)Math.toRadians(18.0);
   private static final long ARRIVAL_ACCESS_RETRY_MS = 1800L;
   private static final long ARRIVAL_ACCESS_TIMEOUT_MS = 10000L;
   private static final long RECOVERY_COOLDOWN_MS = 900L;
   private static final long BRAKE_TO_REVERSE_MAX_MS = 1300L;
   private static final long REVERSE_MIN_MS = 650L;
   private static final long REVERSE_MAX_MS = 2300L;
   private static final long TURNAROUND_SCAN_INTERVAL_MS = 100L;
   private static final float FORWARD_TURNAROUND_MAX_SPEED_KMH = 12.0F;
   private static final float OFF_ROAD_CRUISE_KMH = 28.0F;
   private static final float TRACKED_PIVOT_ANGLE_RADIANS = (float)Math.toRadians(12.0);
   private static final float TRACKED_PIVOT_STOP_SPEED_KMH = 0.55F;
   private static final float CONVOY_RETARGET_DISTANCE = 24.0F;
   private static final float CONVOY_ROUTE_END_DISTANCE = 10.0F;
   private static final long CONVOY_RETARGET_INTERVAL_MS = 1500L;
   private static final float CONVOY_ROUTE_LOOKAHEAD_MIN = 32.0F;
   private static final float CONVOY_ROUTE_LOOKAHEAD_MAX = 52.0F;
   private static final float CONVOY_LEADER_DIRECTION_SAMPLE = 3.0F;
   private static final float CONVOY_BRAKE_DECELERATION_MPS2 = 2.45F;
   private static final float CONVOY_REACTION_SECONDS = 0.4F;
   private static final float CONVOY_META_MIN_SPEED_KMH = 55.0F;
   private static final float CONVOY_META_MAX_STEP_SECONDS = 0.25F;
   private static final long META_MATERIALIZE_RETRY_MS = 250L;
   private static final long PHYSICS_REPAIR_RETRY_MS = 1000L;
   private static final WeakHashMap<IsoPlayer, NPCVehicleDriver.DriveOrder> ORDERS = new WeakHashMap<>();
   private static final WeakHashMap<IsoPlayer, Boolean> COMPLETED_ARRIVALS = new WeakHashMap<>();
   private static final WeakHashMap<IsoPlayer, Boolean> BLOCKED_ARRIVALS = new WeakHashMap<>();
   private static final WeakHashMap<IsoPlayer, NPCVehicleDriver.SpeedMode> SPEED_MODES = new WeakHashMap<>();
   private static final WeakHashMap<BaseVehicle, Long> PHYSICS_REPAIR_ATTEMPTS = new WeakHashMap<>();
   private static volatile boolean optimizedDriving = true;

   private NPCVehicleDriver() {
   }

   public static synchronized void reset() {
      ORDERS.clear();
      COMPLETED_ARRIVALS.clear();
      BLOCKED_ARRIVALS.clear();
      SPEED_MODES.clear();
      PHYSICS_REPAIR_ATTEMPTS.clear();
   }

   public static synchronized boolean orderDriveTo(IsoPlayer var0, float var1, float var2, float var3) {
      COMPLETED_ARRIVALS.remove(var0);
      BLOCKED_ARRIVALS.remove(var0);
      Object var4 = VehicleAccess.getCurrentVehicle(var0);
      if (!canOwnDriveOrder(var0, var4)) {
         return false;
      } else {
         BaseVehicle var5 = (BaseVehicle)var4;
         boolean var6 = !var5.addedToWorld;
         VehicleAccess.VehicleGeometry var7 = VehicleAccess.getVehicleGeometry(var4);
         float var8 = VehicleAccess.getVehicleX(var4);
         float var9 = VehicleAccess.getVehicleY(var4);
         float var10 = VehicleAccess.getVehicleZ(var4);
         Vector3f var11 = VehicleAccess.getForwardVector(var4);
         float var12 = var11 != null ? var11.x : 1.0F;
         float var13 = var11 != null ? var11.z : 0.0F;
         float var14 = (float)Math.sqrt(var12 * var12 + var13 * var13);
         if (var14 > 0.001F) {
            var12 /= var14;
            var13 /= var14;
         } else {
            var12 = 1.0F;
            var13 = 0.0F;
         }

         if (!var6 && Math.abs(var10 - var3) < 0.5F && distanceSquared(var8, var9, var1, var2) <= 0.0144F) {
            ORDERS.remove(var0);
            COMPLETED_ARRIVALS.put(var0, true);
            VehicleAccess.stopDriverControls(var0, true);
            return true;
         } else {
            if (!var6
               && Math.abs(var10 - var3) < 0.5F
               && distanceSquared(var8, var9, var1, var2) <= 2304.0F
               && (!VehicleRoadPath.isTrustedRoadPoint(var8, var9, var10) || !VehicleRoadPath.isTrustedRoadPoint(var1, var2, var3))) {
               VehicleLocalAccessPlanner.Search var15 = VehicleLocalAccessPlanner.beginLoadedPointSearch(
                  var4, var8, var9, var1, var2, var3, var12, var13, var7, 0.25F, Float.NaN, Float.NaN
               );
               if (var15 != null && !var15.done) {
                  ArrayList var16 = new ArrayList();
                  var16.add(new VehicleRoadPath.Waypoint(var8, var9, var10));
                  var16.add(new VehicleRoadPath.Waypoint(var1, var2, var3));
                  VehicleRoadPath.Route var17 = new VehicleRoadPath.Route(var16, new ArrayList<>(), false, false, "pending-local");
                  NPCVehicleDriver.DriveOrder var18 = new NPCVehicleDriver.DriveOrder(var17, var17, null, var1, var2, var3, speedModeFor(var0), var7);
                  var18.pendingDirectSearch = var15;
                  var18.pendingDirectX = var8;
                  var18.pendingDirectY = var9;
                  var18.meta.rememberVehicleOccupants(var5, var0);
                  ORDERS.put(var0, var18);
                  return true;
               }
            }

            NPCVehicleDriver.DriveOrder var21 = createRoadDriveOrder(var4, var8, var9, var10, var12, var13, var1, var2, var3, var7, speedModeFor(var0));
            if (var21 == null) {
               return false;
            } else {
               var21.meta.rememberVehicleOccupants(var5, var0);
               ORDERS.put(var0, var21);
               if (var6 && !beginMetaDrive(var0, var21, var5)) {
                  ORDERS.remove(var0);
                  return false;
               } else {
                  return true;
               }
            }
         }
      }
   }

   private static NPCVehicleDriver.DriveOrder createRoadDriveOrder(
      Object var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      VehicleAccess.VehicleGeometry var9,
      NPCVehicleDriver.SpeedMode var10
   ) {
      return createRoadDriveOrder(var0, var1, var2, var3, var4, var5, var6, var7, var8, var9, var10, null);
   }

   private static NPCVehicleDriver.DriveOrder createRoadDriveOrder(
      Object var0,
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      VehicleAccess.VehicleGeometry var9,
      NPCVehicleDriver.SpeedMode var10,
      VehicleRouteBlockage var11
   ) {
      boolean var12 = !(var0 instanceof BaseVehicle) || !((BaseVehicle)var0).addedToWorld;
      VehicleLocalAccessPlanner.Path var13 = var12 ? null : VehicleLocalAccessPlanner.findDeparture(var0, var1, var2, var3, var4, var5, var9);
      VehicleRoadPath.Waypoint var14 = var13 != null ? var13.last() : null;
      float var15 = var14 != null && !var13.alreadyOnRoad ? var14.x : var1;
      float var16 = var14 != null && !var13.alreadyOnRoad ? var14.y : var2;
      VehicleSemanticRoutePlanner.Plan var17 = VehicleSemanticRoutePlanner.planWithIntent(var15, var16, var3, var6, var7, var8, var9, var11);
      VehicleRoadPath.Route var18 = var17 != null ? var17.activeRoute : null;
      if ((var18 == null || var18.size() < 2 || !var18.snappedToRoad || !var18.reachesDestination)
         && (Math.abs(var15 - var1) > 0.01F || Math.abs(var16 - var2) > 0.01F)) {
         var17 = VehicleSemanticRoutePlanner.planWithIntent(var1, var2, var3, var6, var7, var8, var9, var11);
         var18 = var17 != null ? var17.activeRoute : null;
         var13 = null;
      }

      if (var18 != null && var18.size() >= 2 && var18.snappedToRoad && var18.reachesDestination) {
         NPCVehicleDriver.RoadConnection var19 = connectRoadStart(var0, var12, var18, var1, var2, var3, var4, var5, var9);
         if (var19 == null && var13 != null && !var13.alreadyOnRoad) {
            VehicleSemanticRoutePlanner.Plan var20 = VehicleSemanticRoutePlanner.planWithIntent(var1, var2, var3, var6, var7, var8, var9, var11);
            VehicleRoadPath.Route var21 = var20 != null ? var20.activeRoute : null;
            if (var21 != null && var21.size() >= 2 && var21.snappedToRoad && var21.reachesDestination) {
               var17 = var20;
               var13 = null;
               var19 = connectRoadStart(var0, var12, var21, var1, var2, var3, var4, var5, var9);
            }
         }

         if (var19 == null) {
            logOrderRejection("local-connector", var1, var2, var6, var7, var13, var18, VehicleRoadGridRouteProvider.lastFailureReason());
            return null;
         } else {
            var18 = var19.route;
            float var23 = var19.reversePrefixLength;
            if (!var12 && var11 != null && !VehicleLocalAccessPlanner.loadedRoadPrefixClear(var0, var18, var9)) {
               return null;
            } else {
               NPCVehicleDriver.DriveOrder var24 = new NPCVehicleDriver.DriveOrder(
                  var18, var17 != null ? var17.globalIntent : var18, var17 != null ? var17.shadowRoute : null, var6, var7, var8, var10, var9
               );
               var24.localReverseEndDistance = var23;
               return var24;
            }
         }
      } else {
         logOrderRejection("global-route", var1, var2, var6, var7, var13, var18, VehicleRoadGridRouteProvider.lastFailureReason());
         return null;
      }
   }

   private static NPCVehicleDriver.RoadConnection connectRoadStart(
      Object var0, boolean var1, VehicleRoadPath.Route var2, float var3, float var4, float var5, float var6, float var7, VehicleAccess.VehicleGeometry var8
   ) {
      VehicleRoadPath.Waypoint var9 = var2.get(0);
      return !var1 && !(distanceSquared(var3, var4, var9.x, var9.y) <= 6.25F)
         ? connectLoadedRoadRoute(var0, var2, var3, var4, var5, var6, var7, var8)
         : new NPCVehicleDriver.RoadConnection(var2, 0.0F);
   }

   private static NPCVehicleDriver.RoadConnection connectLoadedRoadRoute(
      Object var0, VehicleRoadPath.Route var1, float var2, float var3, float var4, float var5, float var6, VehicleAccess.VehicleGeometry var7
   ) {
      if (var1 != null && var1.size() >= 2) {
         VehicleRoadPath.Waypoint var8 = var1.get(0);
         VehicleRoadPath.Waypoint var9 = var1.get(1);
         float var10 = var9.x - var8.x;
         float var11 = var9.y - var8.y;
         float var12 = (float)Math.hypot(var10, var11);
         if (var12 < 0.001F) {
            return null;
         } else {
            float var13 = var10 / var12;
            float var14 = var11 / var12;
            VehicleLocalAccessPlanner.Path var15 = VehicleLocalAccessPlanner.connectLoadedExact(
               var0,
               var2,
               var3,
               VehicleDrivingLine.bodyCenterX(var8.x, var13, var14, var7),
               VehicleDrivingLine.bodyCenterY(var8.y, var13, var14, var7),
               var4,
               var5,
               var6,
               var7,
               var13,
               var14
            );
            if (var15 != null && VehicleLocalAccessPlanner.validateLoaded(var0, var15, var7)) {
               VehicleRoadPath.Route var16 = VehicleLocalAccessPlanner.prepend(var1, var15, var7);
               if (VehicleLocalAccessPlanner.followedLoaded(var0, var16, var15, var7, var2, var3, (float)Math.atan2(var6, var5))) {
                  return new NPCVehicleDriver.RoadConnection(var16, var15.reversePrefixLength);
               }
            }

            VehicleLocalAccessPlanner.Search var19 = VehicleLocalAccessPlanner.beginLoadedRouteJoinSearch(var0, var2, var3, var4, var5, var6, var7, var1, 0.0F);
            if (var19 == null) {
               return null;
            } else {
               while (!var19.advance(256)) {
               }

               VehicleLocalAccessPlanner.Path var17 = var19.result;
               if (var17 != null && VehicleLocalAccessPlanner.validateLoaded(var0, var17, var7)) {
                  VehicleRoadPath.Route var18 = var19.joinedRouteDistance <= 0.01F
                     ? VehicleLocalAccessPlanner.prepend(var1, var17, var7)
                     : VehicleLocalAccessPlanner.splice(var1, var17, var19.joinedRouteDistance, var7);
                  return VehicleLocalAccessPlanner.followedLoaded(var0, var18, var17, var7, var2, var3, (float)Math.atan2(var6, var5))
                     ? new NPCVehicleDriver.RoadConnection(var18, var17.reversePrefixLength)
                     : null;
               } else {
                  return null;
               }
            }
         }
      } else {
         return null;
      }
   }

   public static synchronized boolean orderFollowVehicle(IsoPlayer var0, IsoPlayer var1) {
      if (!canOrderFollowVehicle(var0, var1)) {
         return false;
      } else {
         NPCVehicleDriver.DriveOrder var2 = ORDERS.get(var0);
         BaseVehicle var3 = driveVehicleFor(var0);
         BaseVehicle var4 = (BaseVehicle)VehicleAccess.getCurrentVehicle(var1);
         boolean var5 = var2 != null && var2.meta.metaActive;
         float var6 = var5 ? var2.meta.metaX : VehicleAccess.getVehicleX(var3);
         float var7 = var5 ? var2.meta.metaY : VehicleAccess.getVehicleY(var3);
         float var8 = var5 ? var2.meta.metaZ : VehicleAccess.getVehicleZ(var3);
         float var9 = VehicleAccess.getVehicleX(var4);
         float var10 = VehicleAccess.getVehicleY(var4);
         float var11 = VehicleAccess.getVehicleZ(var4);
         if (finitePoint(var6, var7, var8) && finitePoint(var9, var10, var11)) {
            VehicleAccess.VehicleGeometry var12 = VehicleAccess.getVehicleGeometry(var3);
            VehicleAccess.VehicleGeometry var13 = VehicleAccess.getVehicleGeometry(var4);
            float var14 = Math.abs(VehicleAccess.getSpeedKmh(var4));
            float var15 = convoyDesiredGap(var12.halfLength, var13.halfLength, Math.max(Math.abs(VehicleAccess.getSpeedKmh(var3)), var14));
            NPCVehicleDriver.RoutePose var16 = convoyRoadTarget(ORDERS.get(var1), null, var4, var9, var10, var11, var14);
            NPCVehicleDriver.DriveOrder var17;
            if (var2 != null && var2.meta.metaActive) {
               long var18 = System.currentTimeMillis();
               if (!var2.retargetFollowRoad(var6, var7, var8, var16.x, var16.y, var16.z, var18)) {
                  return false;
               }

               var2.anchorMetaRoute();
               var2.meta.metaCancelRequested = false;
               var2.meta.metaVehicleWasRunning = true;
               var17 = var2;
            } else {
               if (!orderDriveTo(var0, var16.x, var16.y, var16.z)) {
                  return false;
               }

               var17 = ORDERS.get(var0);
            }

            if (var17 == null) {
               return false;
            } else {
               var17.follow = new NPCVehicleDriver.FollowState(var1, var3, var4, var16.x, var16.y, var16.z, var9, var10, System.currentTimeMillis());
               return true;
            }
         } else {
            return false;
         }
      }
   }

   public static synchronized boolean canOrderFollowVehicle(IsoPlayer var0, IsoPlayer var1) {
      if (var0 != null && var1 != null && var0 != var1 && !var0.isDead() && !var1.isDead() && !var0.isLocalPlayer()) {
         BaseVehicle var2 = driveVehicleFor(var0);
         Object var3 = VehicleAccess.getCurrentVehicle(var1);
         return var2 != null && var3 instanceof BaseVehicle && var2 != var3 && canOwnDriveOrder(var0, var2) && VehicleAccess.isDriver(var1, var3);
      } else {
         return false;
      }
   }

   private static BaseVehicle driveVehicleFor(IsoPlayer var0) {
      Object var1 = VehicleAccess.getCurrentVehicle(var0);
      if (var1 instanceof BaseVehicle) {
         return (BaseVehicle)var1;
      } else {
         NPCVehicleDriver.DriveOrder var2 = var0 != null ? ORDERS.get(var0) : null;
         NPCVehicleDriver.MetaDriveState var3 = var2 != null ? var2.meta : null;
         return var3 != null && var3.metaActive && var3.metaSeat(var0) == 0 ? var3.metaVehicle : null;
      }
   }

   private static boolean canOwnDriveOrder(IsoPlayer var0, Object var1) {
      if (var0 != null && !var0.isDead() && !var0.isLocalPlayer() && var1 instanceof BaseVehicle) {
         BaseVehicle var2 = (BaseVehicle)var1;

         try {
            if (!var2.addedToWorld) {
               NPCVehicleDriver.DriveOrder var3 = ORDERS.get(var0);
               if (var3 != null && var3.meta.metaActive && var3.meta.metaVehicle == var2) {
                  return var3.meta.metaSeat(var0) == 0;
               }
            }

            return var2.isDriver(var0) && var2.isOperational();
         } catch (Throwable var4) {
            return false;
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean isFollowingVehicle(IsoPlayer var0, IsoPlayer var1) {
      NPCVehicleDriver.DriveOrder var2 = var0 != null ? ORDERS.get(var0) : null;
      return var2 != null && var2.follow != null && (var1 == null || var2.follow.leader == var1);
   }

   public static synchronized boolean isMetaOccupant(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         for (NPCVehicleDriver.DriveOrder var2 : ORDERS.values()) {
            NPCVehicleDriver.MetaDriveState var3 = var2 != null ? var2.meta : null;
            if (var3 != null && var3.metaActive && var3.metaSeat(var0) >= 0) {
               return true;
            }
         }

         return false;
      }
   }

   public static synchronized boolean isOrderedVehicleOccupant(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         for (NPCVehicleDriver.DriveOrder var2 : ORDERS.values()) {
            if (var2 != null && var2.meta.metaSeat(var0) >= 0) {
               return true;
            }
         }

         return false;
      }
   }

   public static synchronized boolean snapshotMetaSeat(IsoNPC var0, NPCData var1) {
      if (var0 != null && var1 != null) {
         for (NPCVehicleDriver.DriveOrder var3 : ORDERS.values()) {
            NPCVehicleDriver.MetaDriveState var4 = var3 != null ? var3.meta : null;
            int var5 = var4 != null && var4.metaActive ? var4.metaSeat(var0) : -1;
            if (var5 >= 0 && NPCPositionGuard.isUsable(var4.metaX, var4.metaY, var4.metaZ)) {
               var1.vehicleX = var4.metaX;
               var1.vehicleY = var4.metaY;
               var1.vehicleSeat = var5;
               var1.vehicleRunning = var4.metaVehicleWasRunning;
               var1.posX = var4.metaX;
               var1.posY = var4.metaY;
               var1.posZ = var4.metaZ;
               var1.hasMetaTarget = false;
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   public static synchronized boolean materializeMetaOccupant(IsoPlayer var0) {
      if (var0 == null) {
         return false;
      } else {
         for (NPCVehicleDriver.DriveOrder var2 : ORDERS.values()) {
            NPCVehicleDriver.MetaDriveState var3 = var2 != null ? var2.meta : null;
            if (var3 != null && var3.metaActive && var3.metaSeat(var0) >= 0 && var3.metaVehicle != null) {
               if (!materializeMetaVehicle(var0, var2, var3.metaVehicle, var3)) {
                  return false;
               }

               return !var3.metaActive && VehicleAccess.getCurrentVehicle(var0) != null;
            }
         }

         return true;
      }
   }

   public static synchronized boolean repairLoadedVehicle(Object var0, float var1, float var2, float var3) {
      if (var0 instanceof BaseVehicle && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         BaseVehicle var4 = (BaseVehicle)var0;

         try {
            return var4.addedToWorld && ensureLoadedVehiclePhysics(var4);
         } catch (Throwable var6) {
            DebugLog.log("[NPCFW][ConvoyMeta] restore repair failed: " + var6.getMessage());
            return false;
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean repairOccupantVehicle(IsoPlayer var0) {
      Object var1 = VehicleAccess.getCurrentVehicle(var0);
      if (!(var1 instanceof BaseVehicle)) {
         return false;
      } else {
         BaseVehicle var2 = (BaseVehicle)var1;
         if (!var2.addedToWorld) {
            BaseVehicle var3 = findLoadedVehicleBySqlId(var2);
            if (var3 == null || !rebindVehicleOccupants(var2, var3, var0)) {
               return false;
            }

            var2 = var3;
         }

         if (ensureLoadedVehiclePhysics(var2)) {
            PHYSICS_REPAIR_ATTEMPTS.remove(var2);
            return true;
         } else {
            long var7 = System.currentTimeMillis();
            Long var5 = PHYSICS_REPAIR_ATTEMPTS.get(var2);
            if (var5 != null && var7 - var5 < 1000L) {
               return false;
            } else {
               PHYSICS_REPAIR_ATTEMPTS.put(var2, var7);
               boolean var6 = repairLoadedVehicle(var2, var2.getX(), var2.getY(), var2.getZ());
               if (var6) {
                  PHYSICS_REPAIR_ATTEMPTS.remove(var2);
                  DebugLog.log("[NPCFW][ConvoyMeta] repaired missing controlled vehicle physics=" + var2.getSqlId());
               }

               return var6;
            }
         }
      }
   }

   private static boolean ensureLoadedVehiclePhysics(BaseVehicle var0) {
      if (var0 != null && var0.addedToWorld) {
         boolean var1 = var0.getParts().getOwner() == var0;

         for (int var2 = 0; var1 && var2 < var0.getPartCount(); var2++) {
            VehiclePart var3 = var0.getPartByIndex(var2);
            var1 = var3 == null || var3.getVehicle() == var0;
         }

         if (!var1) {
            var0.getParts().setOwner(var0);
         }

         if (var0.getController() == null) {
            var0.createPhysics();
         }

         return var0.getController() != null && var0.getParts().getOwner() == var0;
      } else {
         return false;
      }
   }

   private static boolean rebindVehicleOccupants(BaseVehicle var0, BaseVehicle var1, IsoPlayer var2) {
      if (var0 != null && var1 != null && var2 != null && ensureLoadedVehiclePhysics(var1)) {
         int var3 = var0.getSeat(var2);
         if (var3 < 0) {
            return false;
         } else {
            for (int var4 = 0; var4 < var0.getMaxPassengers(); var4++) {
               IsoGameCharacter var5 = var0.getCharacter(var4);
               if (var5 != null && var1.isSeatInstalled(var4)) {
                  IsoGameCharacter var6 = var1.getCharacter(var4);
                  if (var6 == var5) {
                     var0.clearPassenger(var4);
                     if (var5 instanceof IsoPlayer) {
                        VehicleAccess.reconcilePassengerPosition((IsoPlayer)var5);
                     }
                  } else if (var6 == null && var0.exitRSync(var5)) {
                     if (!var1.enterRSync(var4, var5, var1)) {
                        var0.enterRSync(var4, var5, var0);
                     } else if (var5 instanceof IsoPlayer) {
                        VehicleAccess.reconcilePassengerPosition((IsoPlayer)var5);
                     }
                  }
               }
            }

            if (var1.getSeat(var2) != var3) {
               return false;
            } else {
               for (NPCVehicleDriver.DriveOrder var8 : ORDERS.values()) {
                  if (var8 != null) {
                     if (var8.follow != null) {
                        if (var8.follow.followerVehicle == var0) {
                           var8.follow.followerVehicle = var1;
                        }

                        if (var8.follow.leaderVehicle == var0) {
                           var8.follow.leaderVehicle = var1;
                        }
                     }

                     if (var8.meta.metaVehicle == var0) {
                        var8.meta.metaVehicle = var1;
                     }
                  }
               }

               DebugLog.log("[NPCFW][VehicleMeta] rebound stale vehicle=" + var0.getSqlId() + " to loaded instance");
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static void logOrderRejection(
      String var0, float var1, float var2, float var3, float var4, VehicleLocalAccessPlanner.Path var5, VehicleRoadPath.Route var6, String var7
   ) {
      String var8 = var5 == null ? "none" : (var5.alreadyOnRoad ? "already-road" : "local-path");
      String var9 = var6 == null ? "none" : var6.source + ":" + var6.size() + ":snap=" + var6.snappedToRoad + ":complete=" + var6.reachesDestination;
      DebugLog.log(
         String.format(
            Locale.ROOT,
            "[NPCFW][DriveOrder] rejected=%s from=(%.1f,%.1f) to=(%.1f,%.1f) portal=%s graph=%s route=%s",
            var0,
            var1,
            var2,
            var3,
            var4,
            var8,
            var7 != null ? var7 : "ok",
            var9
         )
      );
   }

   private static NPCVehicleDriver.Direction2 routeEndDirection(VehicleRoadPath.Route var0) {
      if (var0 != null && var0.size() >= 2) {
         VehicleRoadPath.Waypoint var1 = var0.get(var0.size() - 1);
         VehicleRoadPath.Waypoint var2 = var0.get(var0.size() - 2);
         float var3 = var1.x - var2.x;
         float var4 = var1.y - var2.y;
         float var5 = (float)Math.sqrt(var3 * var3 + var4 * var4);
         return var5 > 0.001F ? new NPCVehicleDriver.Direction2(var3 / var5, var4 / var5) : new NPCVehicleDriver.Direction2(1.0F, 0.0F);
      } else {
         return new NPCVehicleDriver.Direction2(1.0F, 0.0F);
      }
   }

   private static float distanceSquared(float var0, float var1, float var2, float var3) {
      float var4 = var2 - var0;
      float var5 = var3 - var1;
      return var4 * var4 + var5 * var5;
   }

   static boolean routeStartsBehind(VehicleRoadPath.Route var0, float var1, float var2, float var3, float var4) {
      if (var0 != null && var0.size() >= 2) {
         float var5 = Math.min(12.0F, var0.totalLength);

         for (int var6 = 1; var6 < var0.size(); var6++) {
            float var7 = var0.cumulativeDistances[var6 - 1];
            float var8 = var0.cumulativeDistances[var6];
            if (var7 >= var5) {
               break;
            }

            if (!(var8 <= var7)) {
               float var9 = Math.min(1.0F, (var5 - var7) / (var8 - var7));
               VehicleRoadPath.Waypoint var10 = var0.get(var6 - 1);
               VehicleRoadPath.Waypoint var11 = var0.get(var6);
               float var12 = var10.x + (var11.x - var10.x) * var9 - var1;
               float var13 = var10.y + (var11.y - var10.y) * var9 - var2;
               float var14 = var12 * var12 + var13 * var13;
               if (var14 >= 6.25F && var12 * var3 + var13 * var4 < -0.15F * (float)Math.sqrt(var14)) {
                  return true;
               }

               if (var8 >= var5) {
                  break;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   static boolean blockedRerouteAllowed(VehicleRoadPath.Route var0, VehicleRouteBlockage var1, float var2, float var3, float var4, float var5) {
      if (var1 == null) {
         return true;
      } else {
         float var6 = Math.max(20.0F, var1.radius + 12.0F);
         return distanceSquared(var2, var3, var1.x, var1.y) > var6 * var6 || !routeStartsBehind(var0, var2, var3, var4, var5);
      }
   }

   static VehicleRoadPath.Route detourGoalRoute(VehicleRoadPath.Route var0, VehicleRoadPath.Route var1) {
      return var0 != null && !var0.snappedToRoad && var1 != null && var1.snappedToRoad && var1.size() >= 2 ? var1 : var0;
   }

   static boolean blockedRerouteReasonable(float var0, float var1) {
      return Float.isFinite(var0) && Float.isFinite(var1) && var1 <= Math.max(var0 + 300.0F, var0 * 1.75F);
   }

   static boolean blockagePassed(VehicleRouteBlockage var0, float var1, float var2, float var3, float var4) {
      if (var0 == null) {
         return false;
      } else {
         float var5 = var0.x - var1;
         float var6 = var0.y - var2;
         float var7 = var0.radius + 8.0F;
         return var5 * var5 + var6 * var6 > var7 * var7 && var5 * var3 + var6 * var4 < -var0.radius - 3.0F;
      }
   }

   static boolean retainStaticStop(long var0, long var2, float var4, boolean var5, boolean var6, boolean var7) {
      return var5 && var2 >= var0 && var2 - var0 <= 700L && var4 <= 0.5625F && !var6 && !var7;
   }

   static boolean requestedLocationReached(float var0, float var1, float var2, float var3) {
      return distanceSquared(var0, var1, var2, var3) <= 16.0F;
   }

   static boolean arrivalRouteResolved(VehicleRoadPath.Route var0, float var1, float var2, float var3) {
      if (var0 != null && !var0.isEmpty() && var0.reachesDestination && !"pending-local".equals(var0.source)) {
         VehicleRoadPath.Waypoint var4 = var0.get(var0.size() - 1);
         return requestedLocationReached(var4.x, var4.y, var1, var2)
            && (
               "local-destination".equals(var0.source)
                  || "local-access".equals(var0.source)
                  || distanceSquared(var4.x, var4.y, var1, var2) <= 0.0625F
                  || VehicleRoadPath.isTrustedRoadPoint(var1, var2, var3)
            );
      } else {
         return false;
      }
   }

   private static boolean finitePoint(float var0, float var1, float var2) {
      return Float.isFinite(var0) && Float.isFinite(var1) && Float.isFinite(var2);
   }

   static float convoyDesiredGap(float var0, float var1, float var2) {
      return Math.max(0.0F, var0) + Math.max(0.0F, var1) + clamp(2.0F + Math.max(0.0F, var2) * 0.11F, 4.0F, 18.0F);
   }

   static boolean convoyShouldBrake(float var0, float var1, float var2, float var3, float var4) {
      if (!(var0 <= var2) && (!(var3 <= 1.5F) || !(var0 <= var1 + 1.0F))) {
         float var5 = Math.max(0.0F, var4 - var3) / 3.6F;
         float var6 = var5 * 0.4F + var5 * var5 / 4.9F;
         return var5 > 0.0F && var0 <= var2 + var6;
      } else {
         return true;
      }
   }

   static float convoyRouteLookahead(float var0) {
      return clamp(30.0F + Math.max(0.0F, var0) * 0.22F, 32.0F, 52.0F);
   }

   static float convoyProjectedGap(float var0, float var1, float var2, float var3) {
      float var4 = var1 - var0;
      return var4 > 0.0F && var2 <= 6.0F ? var4 : var3;
   }

   static float convoySpeedCap(float var0, float var1, float var2) {
      if (var0 >= var1 + 8.0F) {
         return 0.0F;
      } else {
         float var3 = Math.max(0.0F, var0 - var1) * 1.5F;
         return Math.max(2.5F, Math.max(0.0F, var2) + var3);
      }
   }

   static float convoyCatchupCruise(float var0, float var1, float var2, float var3, float var4) {
      float var5 = Float.isFinite(var1) && var1 > 0.0F ? Math.min(160.0F, var1 + 30.0F) : var0;
      float var6 = clamp((var2 - var3) * 1.5F, 0.0F, 30.0F);
      return Math.max(var0, Math.min(var5, Math.max(0.0F, var4) + var6));
   }

   static boolean convoyShouldRetarget(long var0, float var2, float var3) {
      return var0 < 1500L ? false : var2 >= 576.0F || var3 <= 100.0F && var2 >= 100.0F;
   }

   static boolean convoyEndpointExpired(float var0, float var1) {
      return var1 > 1.5F && var0 < -0.5F;
   }

   public static synchronized void stopDriving(IsoPlayer var0) {
      if (var0 != null) {
         NPCVehicleDriver.DriveOrder var1 = ORDERS.get(var0);
         if (var1 != null && var1.meta.metaActive) {
            var1.meta.metaCancelRequested = true;
         } else {
            ORDERS.remove(var0);
            BLOCKED_ARRIVALS.remove(var0);
            VehicleAccess.stopDriverControls(var0, true);
         }
      }
   }

   public static synchronized boolean isDriving(IsoPlayer var0) {
      return var0 != null && ORDERS.containsKey(var0);
   }

   public static synchronized boolean consumeCompletedArrival(IsoPlayer var0) {
      return var0 != null && Boolean.TRUE.equals(COMPLETED_ARRIVALS.remove(var0));
   }

   public static synchronized boolean consumeBlockedArrival(IsoPlayer var0) {
      return var0 != null && Boolean.TRUE.equals(BLOCKED_ARRIVALS.remove(var0));
   }

   public static synchronized boolean setSpeedMode(IsoPlayer var0, String var1) {
      if (var0 == null) {
         return false;
      } else {
         NPCVehicleDriver.SpeedMode var2 = NPCVehicleDriver.SpeedMode.fromName(var1);
         SPEED_MODES.put(var0, var2);
         NPCVehicleDriver.DriveOrder var3 = ORDERS.get(var0);
         if (var3 != null) {
            var3.speedMode = var2;
            if (var3.speedController != null) {
               var3.speedController.reset();
            }
         }

         return true;
      }
   }

   public static synchronized String getSpeedMode(IsoPlayer var0) {
      return speedModeFor(var0).luaName;
   }

   private static NPCVehicleDriver.SpeedMode speedModeFor(IsoPlayer var0) {
      NPCVehicleDriver.SpeedMode var1 = var0 != null ? SPEED_MODES.get(var0) : null;
      return var1 != null ? var1 : NPCVehicleDriver.SpeedMode.MAX;
   }

   public static boolean setDebugEnabled(boolean var0) {
      return VehicleDebugRenderer.setEnabled(var0);
   }

   public static boolean toggleDebug() {
      return VehicleDebugRenderer.toggle();
   }

   public static boolean isDebugEnabled() {
      return VehicleDebugRenderer.isEnabled();
   }

   public static boolean setOptimizedDriving(boolean var0) {
      optimizedDriving = var0;
      return optimizedDriving;
   }

   public static boolean isOptimizedDriving() {
      return optimizedDriving;
   }

   static synchronized NPCVehicleDriver.Telemetry telemetryForVehicle(Object var0) {
      if (var0 == null) {
         return null;
      } else {
         for (Entry var2 : ORDERS.entrySet()) {
            IsoPlayer var3 = (IsoPlayer)var2.getKey();
            NPCVehicleDriver.DriveOrder var4 = (NPCVehicleDriver.DriveOrder)var2.getValue();
            if (var3 != null && var4 != null && VehicleAccess.getCurrentVehicle(var3) == var0) {
               return var4.telemetry();
            }
         }

         return null;
      }
   }

   public static boolean setRoadDebugEnabled(boolean var0) {
      return VehicleDebugRenderer.setRoadTilesEnabled(var0);
   }

   public static boolean toggleRoadDebug() {
      return VehicleDebugRenderer.toggleRoadTiles();
   }

   public static boolean isRoadDebugEnabled() {
      return VehicleDebugRenderer.isRoadTilesEnabled();
   }

   public static synchronized void tick() {
      Iterator var0 = ORDERS.entrySet().iterator();

      while (var0.hasNext()) {
         Entry var1 = (Entry)var0.next();
         IsoPlayer var2 = (IsoPlayer)var1.getKey();
         NPCVehicleDriver.DriveOrder var3 = (NPCVehicleDriver.DriveOrder)var1.getValue();
         if (var2 == null || var3 == null || !tickOrder(var2, var3)) {
            if (var2 != null && var3 != null) {
               COMPLETED_ARRIVALS.put(var2, var3.reachedRequestedLocation(var2));
            }

            if (var2 != null && var3 != null && var3.routeBlocked) {
               BLOCKED_ARRIVALS.put(var2, true);
            }

            if (var2 != null) {
               VehicleAccess.stopDriverControls(var2, !var2.isLocalPlayer());
            }

            var0.remove();
         }
      }
   }

   private static boolean tickOrder(IsoPlayer var0, NPCVehicleDriver.DriveOrder var1) {
      Object var2 = VehicleAccess.getCurrentVehicle(var0);
      if (var1.meta.metaActive) {
         return tickMetaDrive(var0, var1);
      } else {
         if (var2 == null && var1.meta.metaVehicle != null && !var1.meta.metaVehicle.addedToWorld) {
            var2 = var1.meta.metaVehicle;
         }

         if (shouldBeginMetaDrive(var0, var1, var2)) {
            return beginMetaDrive(var0, var1, (BaseVehicle)var2);
         } else if (!VehicleAccess.isDriver(var0, var2)) {
            return false;
         } else if (var0.isLocalPlayer()) {
            return false;
         } else {
            var1.meta.rememberVehicleOccupants((BaseVehicle)var2, var0);
            if (!VehicleAccess.canDrive(var0)) {
               return waitingForVehiclePhysics(var0, var2);
            } else {
               float var3 = VehicleAccess.getVehicleX(var2);
               float var4 = VehicleAccess.getVehicleY(var2);
               float var5 = VehicleAccess.getVehicleZ(var2);
               float var6 = VehicleAccess.getSpeedKmh(var2);
               float var7 = Math.abs(var6);
               long var8 = System.currentTimeMillis();
               if (var1.pendingDirectSearch != null) {
                  int var92 = var1.advancePendingDirect(var2, var3, var4, var5, var7, var8);
                  if (var92 < 0) {
                     return false;
                  } else {
                     applyDriverControls(var1, var0, 0.0F, false, false, var7 > 0.5F, var8);
                     return true;
                  }
               } else {
                  NPCVehicleDriver.FollowDecision var10 = var1.updateFollow(var2, var3, var4, var5, var7, var8);
                  if (var10 != null && var10.cancel) {
                     return false;
                  } else if (var10 != null && var10.hardStop) {
                     applyDriverControls(var1, var0, 0.0F, false, false, true, var8);
                     return true;
                  } else {
                     if (var1.follow == null) {
                        var1.tryAttachArrival(var2, var8);
                     }

                     VehicleRoadPath.Waypoint var11 = var1.finalWaypoint();
                     if (var11 == null) {
                        return false;
                     } else {
                        float var12 = var11.x - var3;
                        float var13 = var11.y - var4;
                        float var14 = var12 * var12 + var13 * var13;
                        if (var1.follow == null
                           && var1.localReverseEndDistance <= 0.0F
                           && (var1.route.reachesDestination || var1.localDetourObstacle == null)
                           && (var1.route.totalLength <= 4.0F || var1.routeProgress >= var1.route.totalLength - 4.0F)
                           && var14 <= 16.0F) {
                           if (!var1.route.reachesDestination) {
                              if (var1.localDetourObstacle == null && var1.refreshRoute(var3, var4, var5, var8, true)) {
                                 return true;
                              } else if (var1.localDetourObstacle == null && !var1.beginCorridorContinuation(var3, var4, var8)) {
                                 applyDriverControls(var1, var0, 0.0F, false, false, var7 > 1.5F, var8);
                                 return var7 > 1.5F;
                              } else {
                                 applyDriverControls(var1, var0, 0.0F, false, false, var7 > 1.5F, var8);
                                 return true;
                              }
                           } else if (var1.arrivalResolved) {
                              if (var7 > 1.5F) {
                                 applyDriverControls(var1, var0, 0.0F, false, false, true, var8);
                                 return true;
                              } else {
                                 VehicleAccess.stopDriverControls(var0, true);
                                 return false;
                              }
                           } else {
                              if (var1.arrivalWaitStartedMs == 0L) {
                                 var1.arrivalWaitStartedMs = var8;
                              }

                              applyDriverControls(var1, var0, 0.0F, false, false, var7 > 1.5F, var8);
                              return var7 > 1.5F || var1.arrivalSearch != null || var8 - var1.arrivalWaitStartedMs < 10000L;
                           }
                        } else if (!VehicleAccess.isEngineRunning(var2)) {
                           if (!VehicleAccess.isEngineStarted(var2) && var8 - var1.lastEngineTryMs >= 1200L) {
                              VehicleAccess.tryStartEngine(var0, var2);
                              var1.lastEngineTryMs = var8;
                           }

                           applyDriverControls(var1, var0, 0.0F, true, false, false, var8);
                           return true;
                        } else {
                           Vector3f var15 = VehicleAccess.getForwardVector(var2);
                           if (var15 == null) {
                              return false;
                           } else {
                              float var16 = var15.x;
                              float var17 = var15.z;
                              float var18 = (float)Math.sqrt(var16 * var16 + var17 * var17);
                              if (var18 < 0.001F) {
                                 return false;
                              } else {
                                 var16 /= var18;
                                 var17 /= var18;
                                 if (var1.localReverseEndDistance > 0.0F) {
                                    return tickPlannedReverse(var0, var1, var2, var3, var4, var5, var16, var17, var6, var8);
                                 } else {
                                    float var19 = (float)Math.atan2(var17, var16);
                                    var1.observeHeading(var19, var7, var8);
                                    if (var10 != null && var10.staleRoute) {
                                       applyDriverControls(var1, var0, 0.0F, false, false, false, var8);
                                       return true;
                                    } else {
                                       float var20 = leftLaneGuideX(var3, var16, var17, var1.vehicleGeometry);
                                       float var21 = leftLaneGuideY(var4, var16, var17, var1.vehicleGeometry);
                                       var1.updateMovement(var3, var4, var7, var8);
                                       var1.maybeReplan(var20, var21, var3, var4, var5, var7, var8);
                                       var1.proveMetaAhead(var2);
                                       NPCVehicleDriver.SteeringTarget var22 = var1.lookaheadTarget(var20, var21, var7);
                                       if (var22 == null) {
                                          return false;
                                       } else {
                                          boolean var23 = !VehicleRoadPath.isTrustedRoadPoint(var3, var4, var5);
                                          if (var23) {
                                             NPCVehicleDriver.SteeringTarget var24 = var1.roadRecoveryTarget(var20, var21, var5, var22);
                                             if (var24 != null) {
                                                var22 = var24;
                                             }
                                          }

                                          NPCVehicleDriver.SteeringTarget var96 = var22;
                                          float var25 = var16;
                                          float var26 = var17;
                                          NPCVehicleDriver.Direction2 var27 = var1.scanDirection(var20, var21, var22);
                                          if (var27 != null && var27.isValid()) {
                                             var25 = var27.x;
                                             var26 = var27.y;
                                          }

                                          boolean var28 = !optimizedDriving
                                             || var23
                                             || var1.mode != NPCVehicleDriver.DriveMode.NORMAL
                                             || var1.bypassState.hasCommittedTrajectory()
                                             || var1.turnaroundActive()
                                             || !VehicleRoadPath.isTrustedRoadPoint(var22.x, var22.y, var22.z);
                                          VehicleObstacleScanner.Result var29 = VehicleObstacleScanner.scan(
                                             var0,
                                             var2,
                                             var3,
                                             var4,
                                             var5,
                                             var16,
                                             var17,
                                             var7,
                                             var25,
                                             var26,
                                             var1.route,
                                             var1.lastClosestRoutePoint != null ? var1.lastClosestRoutePoint.routeDistance : var1.routeProgress,
                                             var1.avoidanceSideToAvoid(var8),
                                             var28,
                                             var1.follow != null ? var1.follow.leaderVehicle : null
                                          );
                                          var29 = var1.stabilizeStaticStop(var29, var3, var4, var8);
                                          var1.recordObstacleScan(var29);
                                          var1.updateObstacle(var29, var8, var3, var4, var20, var21, var16, var17);
                                          var29 = var1.filterReleasedObstacle(var29, var8);
                                          if (var1.localDetourObstacle != null) {
                                             VehicleObstacleScanner.Result var100 = var1.localDetourObstacle;
                                             int var102 = var7 <= 1.5F ? var1.advanceLocalDetour(var2, var3, var4, var5, var16, var17, var8) : 0;
                                             if (var102 < 0) {
                                                if (var1.refreshRouteAvoiding(var2, var100, var3, var4, var5, var16, var17, var8)) {
                                                   applyDriverControls(var1, var0, 0.0F, false, false, var7 > 0.5F, var8);
                                                   return true;
                                                } else {
                                                   return recoverBlockedRoute(var0, var1, var2, var100, var3, var4, var5, var16, var17, var7, var8);
                                                }
                                             } else {
                                                applyDriverControls(var1, var0, 0.0F, false, false, var7 > 0.5F, var8);
                                                return true;
                                             }
                                          } else {
                                             if (var1.mode == NPCVehicleDriver.DriveMode.NORMAL && var1.shouldReplanBlockedRoute(var29, var8)) {
                                                boolean var30 = var1.follow == null && var1.beginLocalDetour(var29, var3, var4, var8);
                                                if (!var30 && var1.follow == null && var1.blockedRouteAttempts >= 3) {
                                                   return recoverBlockedRoute(var0, var1, var2, var29, var3, var4, var5, var16, var17, var7, var8);
                                                }

                                                boolean var31 = var30 || var1.refreshRouteAvoiding(var2, var29, var3, var4, var5, var16, var17, var8);
                                                if (var31) {
                                                   boolean var103 = var29.stopNow || var6 < -1.5F;
                                                   applyDriverControls(var1, var0, 0.0F, false, !var103 && var6 > 1.5F, var103 && var7 > 1.5F, var8);
                                                   return true;
                                                }
                                             }

                                             NPCVehicleDriver.SteeringTarget var99 = var1.avoidanceTarget(var20, var21, var7, var8);
                                             boolean var101 = var99 != null;
                                             if (var101) {
                                                var22 = var99;
                                             }

                                             var1.updateTurnCommitment(var8);
                                             boolean var32 = var1.isTurnCommitted(var8);
                                             VehicleTrajectoryPlanner.Result var33;
                                             if (var101) {
                                                float var34 = var1.activeAvoidanceSpeedCap(var8);
                                                var33 = new VehicleTrajectoryPlanner.Result(var22.x, var22.y, var22.z, true, false, var34);
                                             } else if (var23) {
                                                var33 = new VehicleTrajectoryPlanner.Result(var22.x, var22.y, var22.z, false, false, 28.0F);
                                             } else if (var29 != null
                                                && var29.blocked
                                                && usePointObstacleCandidate(var29.kind, var29.dynamic)
                                                && !var1.inLocalCorridor(var3, var4, var5)) {
                                                var33 = VehicleTrajectoryPlanner.choose(
                                                   var3,
                                                   var4,
                                                   var5,
                                                   var16,
                                                   var17,
                                                   var7,
                                                   var22.x,
                                                   var22.y,
                                                   var22.z,
                                                   var25,
                                                   var26,
                                                   var1.lastSteering,
                                                   var29,
                                                   var32,
                                                   var1.isSemanticRoute(),
                                                   var1.vehicleGeometry
                                                );
                                             } else {
                                                var33 = new VehicleTrajectoryPlanner.Result(var22.x, var22.y, var22.z, false, false, 0.0F);
                                             }

                                             boolean var104 = var1.canCrawlPastObstacle(var29, var33, var8);
                                             boolean var35 = isRealObstacleAvoidance(var29, var33);
                                             boolean var36 = var101 || var35 || var104;
                                             var22 = new NPCVehicleDriver.SteeringTarget(var33.targetX, var33.targetY, var33.targetZ);
                                             float var37 = var22.x - var3;
                                             float var38 = var22.y - var4;
                                             float var39 = var37 * var37 + var38 * var38;
                                             float var40 = (float)Math.sqrt(var39);
                                             if (var40 < 0.35F) {
                                                var22 = var1.nextFallbackTarget();
                                                if (var22 == null) {
                                                   return false;
                                                }

                                                var37 = var22.x - var3;
                                                var38 = var22.y - var4;
                                                var39 = var37 * var37 + var38 * var38;
                                                var40 = (float)Math.sqrt(var39);
                                                if (var40 < 0.35F) {
                                                   return true;
                                                }
                                             }

                                             var1.recordObstaclePlan(var22, var36, var33);
                                             float var41 = var22.x - var20;
                                             float var42 = var22.y - var21;
                                             float var43 = (float)Math.sqrt(var41 * var41 + var42 * var42);
                                             if (var43 < 0.35F) {
                                                return true;
                                             } else {
                                                float var44 = var41 / var43;
                                                float var45 = var42 / var43;
                                                float var46 = clamp(var16 * var44 + var17 * var45, -1.0F, 1.0F);
                                                float var47 = (float)Math.acos(var46);
                                                float var48 = var16 * var45 - var17 * var44;
                                                float var49 = var47;
                                                float var50 = var48;
                                                float var51 = var96.x - var20;
                                                float var52 = var96.y - var21;
                                                float var53 = (float)Math.sqrt(var51 * var51 + var52 * var52);
                                                if (var53 >= 0.35F) {
                                                   float var54 = var51 / var53;
                                                   float var55 = var52 / var53;
                                                   var49 = (float)Math.acos(clamp(var16 * var54 + var17 * var55, -1.0F, 1.0F));
                                                   var50 = var16 * var55 - var17 * var54;
                                                }

                                                boolean var109 = !var36
                                                   && (!var23 && (var29 == null || !var29.blocked) || var1.inLocalCorridor(var3, var4, var5));
                                                float var110 = var109
                                                   ? var1.clearRoadSteering(var48, var47, var43, var7, var8)
                                                   : var1.externalTargetSteering(steeringForSigned(var48, var47), var47, var8);
                                                if (shouldUseTrackedPivot(VehicleAccess.canPivotInPlace(var2), var109, var47)) {
                                                   applyDriverControls(var1, var0, var110, false, false, var7 > 0.55F, var8);
                                                   return true;
                                                } else {
                                                   if (var1.mode == NPCVehicleDriver.DriveMode.BRAKE_TO_REVERSE) {
                                                      if (var7 > 0.75F && var8 - var1.modeStartedMs < 1300L) {
                                                         applyDriverControls(var1, var0, 0.0F, false, false, true, var8);
                                                         return true;
                                                      }

                                                      var1.beginReverse(var8, var110, var19);
                                                   }

                                                   if (var1.mode == NPCVehicleDriver.DriveMode.REVERSING) {
                                                      if (var1.isTurnaroundReverseRecovery()) {
                                                         var1.updateTurnaroundReverseHeading(var19);
                                                         var1.recordTurnaroundReverseProgress(var3, var4);
                                                         boolean var111 = VehicleObstacleScanner.turnaroundReverseStillClear(
                                                            var0, var2, var3, var4, var5, var16, var17, var1.turnaroundReverseSide(), var7
                                                         );
                                                         var1.recordTurnaroundReverseClear(var111);
                                                         if (!var111) {
                                                            var1.recordTurnaroundEvent("reverse_arc_became_blocked", var8);
                                                            var1.finishRecovery(var8);
                                                            VehicleObstacleScanner.invalidate(var2);
                                                            applyDriverControls(var1, var0, 0.0F, false, false, true, var8);
                                                            return true;
                                                         }
                                                      }

                                                      if (var1.isStuckReverseRecovery() && var1.shouldScanStuckReverse(var8)) {
                                                         boolean var112 = VehicleObstacleScanner.stuckReverseStillClear(
                                                            var0, var2, var3, var4, var5, var16, var17, var1.stuckReverseSteering(), var7
                                                         );
                                                         if (!var112) {
                                                            boolean var116 = var1.finishRecovery(var8);
                                                            VehicleObstacleScanner.invalidate(var2);
                                                            if (var116) {
                                                               var1.retryDetourObstacle = null;
                                                               var1.refreshRouteAfterStuckRecovery(var3, var4, var5, var8, "reverse_blocked");
                                                            }

                                                            applyDriverControls(var1, var0, 0.0F, false, false, true, var8);
                                                            return true;
                                                         }
                                                      }

                                                      if (var1.canFinishReverse(var49, var7, var8, var3, var4)) {
                                                         if (var1.isTurnaroundReverseRecovery()) {
                                                            var1.recordTurnaroundEvent("reverse_complete", var8);
                                                         }

                                                         boolean var114 = var1.finishRecovery(var8);
                                                         VehicleObstacleScanner.invalidate(var2);
                                                         if (var114 && !var1.retryLocalDetourAfterReverse(var3, var4, var8)) {
                                                            var1.refreshRouteAfterStuckRecovery(var3, var4, var5, var8, "reverse_complete");
                                                         }

                                                         applyDriverControls(var1, var0, 0.0F, false, false, var7 > 1.5F, var8);
                                                         return true;
                                                      } else {
                                                         float var113 = var1.reverseSteering(var110);
                                                         boolean var115 = var7 > 7.0F;
                                                         var1.recordAppliedSteering(var113, var8);
                                                         applyDriverControls(var1, var0, var113, false, !var115, var115, var8);
                                                         return true;
                                                      }
                                                   } else {
                                                      boolean var56 = var1.turnaroundActive();
                                                      float var57 = var56
                                                         ? VehicleTurnaroundManeuver.EXIT_ANGLE_RADIANS
                                                         : (float)Math.toRadians(var36 ? 132.0 : 112.0);
                                                      boolean var58 = var49 > var57;
                                                      boolean var59 = var1.isStuck(var8) && var7 <= 1.1F;
                                                      boolean var60 = !var36 && var1.shouldWaitForObstacle(var29, var8);
                                                      boolean var61 = VehicleAccess.isInvalidChunkAhead(var2);
                                                      boolean var62 = var29 != null && var29.kind == VehicleObstacleScanner.Kind.ROAD_EDGE;
                                                      boolean var63 = var29 != null && var29.stopNow && (var29.immediateVehicleThreat || !var36) && !var62;
                                                      boolean var64 = var33.blockedAhead && !var104 && !var62;
                                                      boolean var65 = var58 && !var36 && !var61 && var7 < 12.0F;
                                                      boolean var66 = var56 || var65;
                                                      int var67 = var1.preferredTurnaroundSide(var110, var50);
                                                      VehicleTurnaroundPlanner.Decision var68 = var66
                                                         ? var1.turnaroundDecision(var0, var2, var3, var4, var5, var16, var17, var67, var8)
                                                         : VehicleTurnaroundPlanner.Decision.blocked();
                                                      if (!var56 && var65) {
                                                         var1.beginTurnaround(var68, var49, var19, var8);
                                                         var56 = var1.turnaroundActive();
                                                         var66 = var56;
                                                      }

                                                      VehicleTurnaroundManeuver.Command var69 = var56 && !var61
                                                         ? var1.updateTurnaround(var68, var49, var58, var19, var7, var8)
                                                         : (var56 ? VehicleTurnaroundManeuver.Command.BLOCKED : VehicleTurnaroundManeuver.Command.NONE);
                                                      if (var69 == VehicleTurnaroundManeuver.Command.COMPLETE) {
                                                         var56 = false;
                                                         var66 = false;
                                                      }

                                                      String var70 = var56 ? "committed_maneuver" : turnaroundEligibility(var58, var36, var61, var7);
                                                      String var71 = var1.turnaroundAction(var69);
                                                      var1.recordTurnaroundEvaluation(var66, var70, var67, var68, var71, var8);
                                                      boolean var72 = var69 == VehicleTurnaroundManeuver.Command.FORWARD;
                                                      if (var72) {
                                                         var110 = var1.forwardTurnaroundSteering(var1.turnaroundForwardSide());
                                                      } else if (var69 == VehicleTurnaroundManeuver.Command.START_REVERSE
                                                         && var7 <= 1.5F
                                                         && var1.canStartRecovery(var8)) {
                                                         var1.prepareTurnaroundReverse(var8, var1.turnaroundCommittedReverseSide(), var3, var4);
                                                         var1.recordTurnaroundEvent("brake_to_reverse", var8);
                                                         applyDriverControls(var1, var0, 0.0F, false, false, true, var8);
                                                         return true;
                                                      }

                                                      float var73 = 0.0F;
                                                      boolean var74 = VehicleAccess.isTracked(var2);
                                                      if (var74) {
                                                         var73 = mergeSpeedCap(var73, trackedTurnSpeedCap(var47));
                                                      }

                                                      if (var23 && !var101) {
                                                         var73 = mergeSpeedCap(var73, offRoadSpeedCap(var47, var29 != null && var29.blocked));
                                                      }

                                                      if (var1.inLocalCorridor(var3, var4, var5)) {
                                                         var73 = mergeSpeedCap(
                                                            var73,
                                                            var1.pathFollower != null
                                                               ? var1.pathFollower
                                                                  .localCorridorSpeedCap("local-access".equals(var1.route.source) ? 18.0F : 28.0F)
                                                               : 12.0F
                                                         );
                                                      }

                                                      if (var72) {
                                                         var73 = mergeSpeedCap(var73, var1.turnaroundSpeedCap());
                                                      }

                                                      float var75 = var1.activeObstacleSpeedCap(var29, var8);
                                                      var73 = mergeSpeedCap(var73, var75);
                                                      if (var10 != null) {
                                                         var73 = mergeSpeedCap(var73, var10.speedCapKmh);
                                                      }

                                                      if (shouldApplyLocalPlanSpeedCap(var29, var33, var101, var104)) {
                                                         var73 = mergeSpeedCap(var73, var33.speedCap);
                                                      }

                                                      boolean var76 = var47 > Math.toRadians(82.0);
                                                      NPCVehicleDriver.SpeedMode var77 = var1.speedMode != null
                                                         ? var1.speedMode
                                                         : NPCVehicleDriver.SpeedMode.MAX;
                                                      boolean var78 = var69 == VehicleTurnaroundManeuver.Command.START_REVERSE
                                                         || var69 == VehicleTurnaroundManeuver.Command.BLOCKED;
                                                      boolean var79 = var61
                                                         || !var72 && var63
                                                         || !var72 && var64
                                                         || var78
                                                         || var58 && !var72 && !var66 && var7 > 2.5F;
                                                      boolean var80 = var10 != null && var10.forceCoast
                                                         || !var72 && var60
                                                         || var78
                                                         || var58 && !var72 && !var66;
                                                      float var81 = VehicleAccess.getMaxSpeedKmh(var2);
                                                      float var82 = var74
                                                         ? trackedCruiseSpeed(var81, var77.cruiseFactor, var77.cruiseCap)
                                                         : Math.min(var77.cruiseCap, Math.max(30.0F, var81 * var77.cruiseFactor));
                                                      if (var10 != null) {
                                                         var82 = convoyCatchupCruise(var82, var81, var10.distance, var10.desiredGap, var10.leaderSpeedKmh);
                                                      }

                                                      float var83 = var1.junctionSpeedCap(var82, var77.turnSpeedScale);
                                                      var73 = mergeSpeedCap(var73, var83);
                                                      VehicleSpeedController.Decision var84 = var1.updateSpeedControl(
                                                         var7, var82, var77.turnSpeedScale, var73, var80, var79, var8
                                                      );
                                                      var1.recordTelemetry(var84, var73, var58, var79, var80);
                                                      float var85 = var84.targetSpeedKmh;
                                                      boolean var86 = var84.throttle();
                                                      boolean var87 = var84.decelerate() && var6 > 1.5F;
                                                      boolean var88 = var84.brake() || var84.decelerate() && !var87;
                                                      VehicleBypassRecoveryGate.Action var89 = var1.observeBypassRecovery(
                                                         var1.obstacleBlocksCommittedBypass(var29), var86 && !var79 && !var80, var6, var8
                                                      );
                                                      if (var89 == VehicleBypassRecoveryGate.Action.REPLAN_LOCAL) {
                                                         var1.abandonFailedBypass(var2, var29, var8);
                                                         applyDriverControls(var1, var0, 0.0F, false, false, var7 > 1.5F, var8);
                                                         return true;
                                                      } else if (var89 == VehicleBypassRecoveryGate.Action.REVERSE_CLEARANCE) {
                                                         var1.abandonFailedBypass(var2, var29, var8);
                                                         var1.prepareBypassReverse(var8, var110, var3, var4);
                                                         applyDriverControls(var1, var0, 0.0F, false, false, var7 > 0.75F, var8);
                                                         return true;
                                                      } else if (var89 == VehicleBypassRecoveryGate.Action.REPLAN_GLOBAL) {
                                                         var1.abandonFailedBypass(var2, var29, var8);
                                                         if (var1.follow != null || !var1.beginLocalDetour(var29, var3, var4, var8)) {
                                                            var1.refreshRouteAfterBypassFailure(var3, var4, var5, var8);
                                                         }

                                                         applyDriverControls(var1, var0, 0.0F, false, false, var7 > 0.75F, var8);
                                                         return true;
                                                      } else {
                                                         var1.observeRecoveryInput(var86 && !var79 && !var80, var6, var8);
                                                         boolean var90 = !var36 && !var60 && !var58 && !var79 && !var80;
                                                         if (var90 && var59 && var1.canStartRecovery(var8) && var1.hasFailedForwardAttempt(var8)) {
                                                            VehicleObstacleScanner.RecoveryPlan var91 = VehicleObstacleScanner.assessStuckRecovery(
                                                               var0, var2, var3, var4, var5, var16, var17, var1.recoverySteeringPreference(var110)
                                                            );
                                                            var1.rememberStuckRecovery(var91, var5);
                                                            VehicleObstacleScanner.invalidate(var2);
                                                            if (var1.shouldReplanBeforeRecovery()) {
                                                               var1.refreshRouteAfterStuckRecovery(var3, var4, var5, var8, "forward_stall");
                                                               var1.markRecoveryReplanAttempted();
                                                               applyDriverControls(var1, var0, 0.0F, false, false, var7 > 0.75F, var8);
                                                               return true;
                                                            }

                                                            if (var1.canReverseAfterReplan() && var91.reverseSafe) {
                                                               var1.prepareStuckReverse(var8, var91, var3, var4);
                                                               applyDriverControls(var1, var0, 0.0F, false, false, var7 > 0.75F, var8);
                                                               return true;
                                                            }

                                                            if (var1.canReverseAfterReplan()) {
                                                               var1.refreshRouteAfterStuckRecovery(var3, var4, var5, var8, "reverse_unavailable");
                                                               var1.deferStuckRecovery(var8);
                                                               var1.markRecoveryReplanAttempted();
                                                               applyDriverControls(var1, var0, 0.0F, false, false, var7 > 0.75F, var8);
                                                               return true;
                                                            }
                                                         }

                                                         VehicleDebugRenderer.drawBypassTrajectory(var1.activeBypassTrajectory());
                                                         VehicleDebugRenderer.draw(
                                                            var1.route,
                                                            var1.shadowRoute,
                                                            var1.waypointIndex,
                                                            var3,
                                                            var4,
                                                            var5,
                                                            var20,
                                                            var21,
                                                            var16,
                                                            var17,
                                                            var7,
                                                            var25,
                                                            var26,
                                                            true,
                                                            var22.x,
                                                            var22.y,
                                                            var22.z,
                                                            var36,
                                                            var29,
                                                            var85,
                                                            var110,
                                                            var86,
                                                            var87,
                                                            var88,
                                                            var58,
                                                            var76
                                                         );
                                                         var1.recordAppliedSteering(var110, var8);
                                                         var1.recordAppliedControls(var110, var86, var87, var88, var8);
                                                         VehicleAccess.applyLongitudinalControl(var0, var110, var86, var87, var88);
                                                         return true;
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
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static boolean recoverBlockedRoute(
      IsoPlayer var0,
      NPCVehicleDriver.DriveOrder var1,
      Object var2,
      VehicleObstacleScanner.Result var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      long var10
   ) {
      if (var9 > 1.5F) {
         applyDriverControls(var1, var0, 0.0F, false, false, true, var10);
         return true;
      } else {
         if (!var1.blockedRouteReverseTried) {
            var1.blockedRouteReverseTried = true;
            VehicleObstacleScanner.RecoveryPlan var12 = VehicleObstacleScanner.assessStuckRecovery(var0, var2, var4, var5, var6, var7, var8, 0.0F);
            if (var12 != null && var12.reverseSafe) {
               var1.rememberStuckRecovery(var12, var6);
               var1.retryDetourObstacle = var3 != null && !var3.dynamic && var1.follow == null ? var3 : null;
               var1.prepareStuckReverse(var10, var12, var4, var5);
               VehicleObstacleScanner.invalidate(var2);
               applyDriverControls(var1, var0, 0.0F, false, false, true, var10);
               return true;
            }
         }

         var1.routeBlocked = true;
         DebugLog.log(String.format(Locale.ROOT, "[NPCFW][Vehicle] route blocked at (%.1f,%.1f) by %s", var4, var5, var3 != null ? var3.kind : "unknown"));
         VehicleAccess.stopDriverControls(var0, true);
         return false;
      }
   }

   private static boolean shouldBeginMetaDrive(IsoPlayer var0, NPCVehicleDriver.DriveOrder var1, Object var2) {
      if (var0 != null && !var0.isDead() && !var0.isLocalPlayer() && var1 != null && var2 instanceof BaseVehicle) {
         BaseVehicle var3 = (BaseVehicle)var2;
         if (!var3.addedToWorld && var1.meta.metaVehicle == var3 && var1.meta.metaSeat(var0) == 0) {
            NPCVehicleDriver.FollowState var4 = var1.follow;
            return var4 == null
                  || var2 == var4.followerVehicle
                     && var4.leader != null
                     && !var4.leader.isDead()
                     && VehicleAccess.getCurrentVehicle(var4.leader) == var4.leaderVehicle
                     && VehicleAccess.isDriver(var4.leader, var4.leaderVehicle)
               ? var1.meta.canSuspendRememberedOccupants()
               : false;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean tickPlannedReverse(
      IsoPlayer var0, NPCVehicleDriver.DriveOrder var1, Object var2, float var3, float var4, float var5, float var6, float var7, float var8, long var9
   ) {
      NPCVehicleDriver.RoutePose var11 = var1.routePoseAtDistance(var1.localReverseEndDistance, 0);
      if (var11 == null) {
         return false;
      } else {
         float var12 = VehicleDrivingLine.guideX(var3, var6, var7, var1.vehicleGeometry);
         float var13 = VehicleDrivingLine.guideY(var4, var6, var7, var1.vehicleGeometry);
         float var14 = (var12 - var11.x) * var6 + (var13 - var11.y) * var7;
         float var15 = Math.abs(var8);
         if (var14 <= 0.65F) {
            if (var15 > 1.5F) {
               applyDriverControls(var1, var0, 0.0F, false, false, true, var9);
               return true;
            } else {
               var1.finishPlannedReverse(var9);
               applyDriverControls(var1, var0, 0.0F, false, false, true, var9);
               return true;
            }
         } else if (var15 > 7.0F || var8 > 1.5F) {
            applyDriverControls(var1, var0, 0.0F, false, false, true, var9);
            return true;
         } else if (!VehicleObstacleScanner.stuckReverseStillClear(var0, var2, var3, var4, var5, var6, var7, 0.0F, var15)) {
            if (var1.localReverseBlockedSinceMs == 0L) {
               var1.localReverseBlockedSinceMs = var9;
            }

            applyDriverControls(var1, var0, 0.0F, false, false, true, var9);
            return var9 - var1.localReverseBlockedSinceMs < 1500L;
         } else {
            var1.localReverseBlockedSinceMs = 0L;
            applyDriverControls(var1, var0, 0.0F, false, true, false, var9);
            return true;
         }
      }
   }

   private static boolean beginMetaDrive(IsoPlayer var0, NPCVehicleDriver.DriveOrder var1, BaseVehicle var2) {
      NPCVehicleDriver.MetaDriveState var3 = var1 != null ? var1.meta : null;
      if (var3 != null && var2 != null && var2.getSqlId() >= 0 && var3.captureMetaOccupants(var2, var0)) {
         NPCVehicleDriver.ClosestRoutePoint var4 = var1.closestRoutePoint(var2.getX(), var2.getY());
         var3.metaVehicle = var2;
         var3.metaVehicleWasRunning = true;
         var3.metaSirenMode = var2.getLightbarSirenModeObject() != null ? var2.getLightbarSirenModeObject().get() : 0;
         var3.metaRouteDistance = var4 != null ? var4.routeDistance : Math.max(0.0F, var1.routeProgress);
         var3.metaRouteSegment = var4 != null ? var4.segmentStartIndex : Math.max(0, var1.waypointIndex - 1);
         var3.metaVerifiedLimitDistance = var1.localReverseEndDistance > 0.0F
            ? var3.metaRouteDistance
            : Math.max(var3.metaRouteDistance, var1.verifiedMetaDistance);
         var3.metaDestinationReached = false;
         VehicleAccess.stopDriverControls(var0, true);
         ArrayList<NPCVehicleDriver.MetaOccupant> var5 = new ArrayList();

         for (NPCVehicleDriver.MetaOccupant var7 : var3.metaOccupants) {
            int var8 = var2.getSeat(var7.character);
            if (var8 >= 0 && !var2.exitRSync(var7.character)) {
               for (NPCVehicleDriver.MetaOccupant var10 : var5) {
                  var2.enterRSync(var10.seat, var10.character, var2);
               }

               var3.restoreVehicleActivity(var2);
               var3.metaOccupants.clear();
               return false;
            }

            if (var8 >= 0) {
               var5.add(var7);
            }
         }

         var3.metaX = var2.getX();
         var3.metaY = var2.getY();
         var3.metaZ = var2.getZ();
         var3.metaStartX = var3.metaX;
         var3.metaStartY = var3.metaY;
         var3.metaHeading = vehicleHeading(var2);
         var3.metaLastTickMs = System.currentTimeMillis();
         var3.metaActive = true;

         for (NPCVehicleDriver.MetaOccupant var12 : var3.metaOccupants) {
            suspendMetaOccupant(var12, var3);
         }

         DebugLog.log(
            "[NPCFW][VehicleMeta] vehicle=" + var2.getSqlId() + " continued after native chunk unload mode=" + (var1.follow != null ? "convoy" : "destination")
         );
         return true;
      } else {
         return false;
      }
   }

   private static boolean tickMetaDrive(IsoPlayer var0, NPCVehicleDriver.DriveOrder var1) {
      NPCVehicleDriver.MetaDriveState var2 = var1 != null ? var1.meta : null;
      BaseVehicle var3 = var2 != null ? var2.metaVehicle : null;
      if (var0 != null && !var0.isDead() && var2 != null && var3 != null) {
         NPCVehicleDriver.FollowState var4 = var1.follow;
         Object var5 = var4 != null && var4.leader != null ? VehicleAccess.getCurrentVehicle(var4.leader) : null;
         boolean var6 = var4 != null
            && var4.leader != null
            && !var4.leader.isDead()
            && var5 == var4.leaderVehicle
            && VehicleAccess.isDriver(var4.leader, var4.leaderVehicle);
         if (var4 != null && !var6) {
            var2.metaCancelRequested = true;
         }

         long var7 = System.currentTimeMillis();
         float var9 = 0.0F;
         if (var6) {
            float var10 = VehicleAccess.getVehicleX(var4.leaderVehicle);
            float var11 = VehicleAccess.getVehicleY(var4.leaderVehicle);
            float var12 = VehicleAccess.getVehicleZ(var4.leaderVehicle);
            if (finitePoint(var10, var11, var12)) {
               float var13 = Math.abs(VehicleAccess.getSpeedKmh(var4.leaderVehicle));
               var4.observeLeaderMotion(var10, var11);
               NPCVehicleDriver.RoutePose var14 = convoyRoadTarget(ORDERS.get(var4.leader), var4, var4.leaderVehicle, var10, var11, var12, var13);
               if (var2.metaDestinationReached
                  || convoyShouldRetarget(
                     var7 - var4.lastRetargetAttemptMs,
                     distanceSquared(var4.routeTargetX, var4.routeTargetY, var14.x, var14.y),
                     var1.distanceSqToFinalWaypoint(var2.metaX, var2.metaY)
                  )) {
                  var4.lastRetargetAttemptMs = var7;
                  if (var1.retargetFollowRoad(var2.metaX, var2.metaY, var2.metaZ, var14.x, var14.y, var14.z, var7)) {
                     var4.routeTargetX = var14.x;
                     var4.routeTargetY = var14.y;
                     var4.routeTargetZ = var14.z;
                     var1.anchorMetaRoute();
                  }
               }

               var9 = Math.max(55.0F, var13 + 25.0F);
               float var15 = VehicleAccess.getMaxSpeedKmh(var3);
               if (Float.isFinite(var15) && var15 > 0.0F) {
                  var9 = Math.min(var9, var15);
               }
            }
         }

         float var16 = var2.metaLastTickMs > 0L ? Math.min(0.25F, Math.max(0.0F, (float)(var7 - var2.metaLastTickMs) / 1000.0F)) : 0.0F;
         var2.metaLastTickMs = var7;
         if (var6 && var9 > 0.0F && var16 > 0.0F) {
            advanceMetaRoute(var1, var2, var9, var16);
         } else if (var4 == null && var16 > 0.0F) {
            advanceDestinationMeta(var1, var3, var2, var16);
         }

         syncMetaOccupants(var2);
         boolean var17 = distanceSquared(var2.metaStartX, var2.metaStartY, var2.metaX, var2.metaY) >= 64.0F;
         boolean var18 = var17 || var2.metaDestinationReached || var2.metaCancelRequested || var2.metaRouteDistance >= var2.metaVerifiedLimitDistance - 0.05F;
         if (var18 && var7 - var2.metaLastMaterializeAttemptMs >= 250L) {
            var2.metaLastMaterializeAttemptMs = var7;
            return materializeMetaVehicle(var0, var1, var3, var2) ? !var2.metaCancelRequested : true;
         } else {
            return true;
         }
      } else {
         return false;
      }
   }

   private static void advanceDestinationMeta(NPCVehicleDriver.DriveOrder var0, BaseVehicle var1, NPCVehicleDriver.MetaDriveState var2, float var3) {
      float var4 = VehicleAccess.getMaxSpeedKmh(var1);
      float var5 = var0.speedMode == NPCVehicleDriver.SpeedMode.MEDIUM ? 45.0F : 70.0F;
      if (Float.isFinite(var4) && var4 > 0.0F) {
         var5 = Math.min(var5, var4);
      }

      advanceMetaRoute(var0, var2, var5, var3);
   }

   private static void advanceMetaRoute(NPCVehicleDriver.DriveOrder var0, NPCVehicleDriver.MetaDriveState var1, float var2, float var3) {
      if (var0.route != null && !var0.route.isEmpty()) {
         var1.metaRouteDistance = Math.min(var1.metaVerifiedLimitDistance, advanceMetaRouteDistance(var1.metaRouteDistance, var0.route.totalLength, var2, var3));
         NPCVehicleDriver.RoutePose var4 = var0.routePoseAtDistance(var1.metaRouteDistance, var1.metaRouteSegment);
         if (var4 == null) {
            var1.metaCancelRequested = true;
         } else {
            var1.metaX = var4.x;
            var1.metaY = var4.y;
            var1.metaZ = var4.z;
            var1.metaRouteSegment = var4.segmentIndex;
            var1.metaHeading = (float)Math.atan2(var4.tangentY, var4.tangentX);
            var1.metaDestinationReached = var1.metaRouteDistance >= var0.route.totalLength - 0.05F;
            var0.routeProgress = var1.metaRouteDistance;
            var0.hasRouteProgress = true;
            var0.waypointIndex = Math.max(var0.waypointIndex, Math.min(var4.segmentIndex + 1, var0.route.size() - 1));
         }
      } else {
         var1.metaCancelRequested = true;
      }
   }

   static float advanceMetaRouteDistance(float var0, float var1, float var2, float var3) {
      return clamp(var0 + Math.max(0.0F, var2) / 3.6F * Math.max(0.0F, var3), 0.0F, Math.max(0.0F, var1));
   }

   private static NPCVehicleDriver.RoutePose convoyRoadTarget(
      NPCVehicleDriver.DriveOrder var0, NPCVehicleDriver.FollowState var1, Object var2, float var3, float var4, float var5, float var6
   ) {
      float var7 = convoyRouteLookahead(var6);
      if (var0 != null && var0.hasRouteProgress && var0.pathFollower != null && !var0.pathFollower.isEmpty()) {
         float var8 = var0.routeProgress + var7;
         VehicleDrivePath.Sample var9 = var0.pathFollower.sample(var8, 0);
         float var10 = var7 + 12.0F;
         if (var9 != null && distanceSquared(var9.x, var9.y, var3, var4) <= var10 * var10) {
            return new NPCVehicleDriver.RoutePose(var9.x, var9.y, var9.z, var9.tangentX, var9.tangentY, var9.sourceSegmentIndex, var9.routeDistance);
         }
      }

      float var12 = var1 != null && var1.hasLeaderDirection ? var1.leaderDirectionX : 0.0F;
      float var13 = var1 != null && var1.hasLeaderDirection ? var1.leaderDirectionY : 0.0F;
      if (var12 * var12 + var13 * var13 < 0.001F) {
         Vector3f var14 = VehicleAccess.getForwardVector(var2);
         if (var14 != null) {
            float var11 = (float)Math.sqrt(var14.x * var14.x + var14.z * var14.z);
            if (var11 > 0.001F) {
               var12 = var14.x / var11;
               var13 = var14.z / var11;
            }
         }
      }

      if (var12 * var12 + var13 * var13 < 0.001F) {
         var12 = 1.0F;
         var13 = 0.0F;
      }

      return new NPCVehicleDriver.RoutePose(var3 + var12 * var7, var4 + var13 * var7, var5, var12, var13, 0, 0.0F);
   }

   private static void setMetaVehiclePosition(BaseVehicle var0, NPCVehicleDriver.MetaDriveState var1) {
      var0.setX(var1.metaX);
      var0.setY(var1.metaY);
      var0.setZ(var1.metaZ);
      var0.jniTransform.origin.x = var1.metaX - WorldSimulation.instance.offsetX;
      var0.jniTransform.origin.z = var1.metaY - WorldSimulation.instance.offsetY;
      if (Float.isFinite(var1.metaHeading)) {
         float var2 = (float)Math.cos(var1.metaHeading);
         float var3 = (float)Math.sin(var1.metaHeading);
         var0.jniTransform.setRotation(new Quaternionf().rotationTo(0.0F, 0.0F, 1.0F, var2, 0.0F, var3));
      }

      var0.polyDirty = true;
      if (var0.getController() != null) {
         var0.setWorldTransform(var0.jniTransform);
      }
   }

   private static void suspendMetaOccupant(NPCVehicleDriver.MetaOccupant var0, NPCVehicleDriver.MetaDriveState var1) {
      IsoNPC var2 = var0 != null && var0.character instanceof IsoNPC ? (IsoNPC)var0.character : null;
      if (var2 != null) {
         var2.setX(var1.metaX);
         var2.setY(var1.metaY);
         var2.setZ(var1.metaZ);
         var2.setDoRender(false);
         var2.setCollidable(false);
         var2.setBlockMovement(true);
         var2.setIgnoreMovement(true);
         var2.setPhaseSuspended(true);
         var2.removeFromWorld();
         var2.removeFromSquare();
         if (IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
            IsoWorld.instance.currentCell.getObjectList().remove(var2);
         }

         syncMetaOccupant(var0, var1);
      }
   }

   private static void syncMetaOccupants(NPCVehicleDriver.MetaDriveState var0) {
      for (NPCVehicleDriver.MetaOccupant var2 : var0.metaOccupants) {
         IsoGameCharacter var3 = var2.character;
         var3.setX(var0.metaX);
         var3.setY(var0.metaY);
         var3.setZ(var0.metaZ);
         syncMetaOccupant(var2, var0);
      }
   }

   private static void syncMetaOccupant(NPCVehicleDriver.MetaOccupant var0, NPCVehicleDriver.MetaDriveState var1) {
      if (var0.character instanceof IsoNPC) {
         NPCData var2 = ((IsoNPC)var0.character).getNPCData();
         if (var2 != null) {
            if (NPCPositionGuard.record(var2, var1.metaX, var1.metaY, var1.metaZ)) {
               var2.vehicleX = var1.metaX;
               var2.vehicleY = var1.metaY;
            }

            var2.vehicleSeat = var0.seat;
            var2.vehicleRunning = var1.metaVehicleWasRunning;
            var2.hasMetaTarget = false;
         }
      }
   }

   private static boolean materializeMetaVehicle(IsoPlayer var0, NPCVehicleDriver.DriveOrder var1, BaseVehicle var2, NPCVehicleDriver.MetaDriveState var3) {
      if (IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         IsoGridSquare var4 = IsoWorld.instance
            .currentCell
            .getGridSquare((int)Math.floor(var3.metaX), (int)Math.floor(var3.metaY), (int)Math.floor(var3.metaZ));
         IsoChunk var5 = var4 != null ? var4.getChunk() : null;
         if (var4 != null && var5 != null) {
            BaseVehicle var6 = findLoadedVehicleBySqlId(var2);
            if (var6 != null) {
               var2 = var6;
               var3.metaVehicle = var6;
               if (var1.follow != null) {
                  var1.follow.followerVehicle = var6;
               }
            }

            float var7 = Float.isFinite(var3.metaHeading) ? var3.metaHeading : 0.0F;
            float var8 = (float)Math.cos(var7);
            float var9 = (float)Math.sin(var7);
            if (!VehicleObstacleScanner.materializationPoseClear(var0, var2, var3.metaX, var3.metaY, var3.metaZ, var8, var9, var1.vehicleGeometry)) {
               return false;
            } else {
               IsoChunk var10 = var2.chunk;
               setMetaVehiclePosition(var2, var3);
               if (var10 != null && var10 != var5) {
                  var10.vehicles.remove(var2);
               }

               var2.setSquare(var4);
               var2.setCurrent(var4);
               var2.chunk = var5;
               if (!var5.vehicles.contains(var2)) {
                  var5.vehicles.add(var2);
               }

               try {
                  if (!var2.addedToWorld) {
                     VirtualVehicleManager.getInstance().removeFromMeta(var2);
                     if (var2.vehicleId != -1 && VehicleIDMap.instance.get(var2.vehicleId) != var2) {
                        var2.vehicleId = -1;
                     }

                     var2.addToWorld();
                  }

                  if (!ensureLoadedVehiclePhysics(var2)) {
                     releaseMetaOccupants(var2, var3);
                     var3.metaActive = false;
                     var3.metaCancelRequested = true;
                     DebugLog.log("[NPCFW][VehicleMeta] vehicle=" + var2.getSqlId() + " returned without physics; occupants released safely");
                     return true;
                  } else {
                     setMetaVehiclePosition(var2, var3);

                     for (NPCVehicleDriver.MetaOccupant var12 : var3.metaOccupants) {
                        if (!var2.isSeatInstalled(var12.seat) || var2.getCharacter(var12.seat) != null || !var2.enterRSync(var12.seat, var12.character, var2)) {
                           releaseMetaOccupant(var2, var12, var3);
                        }
                     }

                     for (NPCVehicleDriver.MetaOccupant var16 : var3.metaOccupants) {
                        if (var16.character instanceof IsoNPC) {
                           IsoNPC var13 = (IsoNPC)var16.character;
                           var13.setPhaseSuspended(false);
                           var13.setBlockMovement(false);
                           var13.setIgnoreMovement(false);
                           var13.setDoRender(true);
                           VehicleAccess.reconcilePassengerPosition(var13);
                           NPCManager.getInstance().ensureWorldReady(var13);
                        }
                     }

                     var3.restoreVehicleActivity(var2);
                     var3.metaActive = false;
                     if (var1.follow != null) {
                        var1.follow.lastRetargetAttemptMs = 0L;
                     }

                     DebugLog.log("[NPCFW][VehicleMeta] vehicle=" + var2.getSqlId() + " returned to physical driving");
                     return true;
                  }
               } catch (Throwable var14) {
                  if (var2.addedToWorld) {
                     releaseMetaOccupants(var2, var3);
                     var3.metaActive = false;
                     var3.metaCancelRequested = true;
                  } else {
                     resuspendMetaOccupants(var2, var3);
                     var2.setSquare(null);
                     var2.setCurrent(null);
                     var5.vehicles.remove(var2);
                     var2.chunk = null;
                  }

                  DebugLog.log("[NPCFW][VehicleMeta] materialize failed: " + var14.getMessage());
                  return var2.addedToWorld;
               }
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static BaseVehicle findLoadedVehicleBySqlId(BaseVehicle var0) {
      if (var0 != null && var0.getSqlId() >= 0 && IsoWorld.instance != null && IsoWorld.instance.currentCell != null) {
         for (BaseVehicle var2 : IsoWorld.instance.currentCell.getVehicles()) {
            if (var2 != null && var2 != var0 && var2.addedToWorld && var2.getSqlId() == var0.getSqlId()) {
               return var2;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static void releaseMetaOccupants(BaseVehicle var0, NPCVehicleDriver.MetaDriveState var1) {
      for (NPCVehicleDriver.MetaOccupant var3 : var1.metaOccupants) {
         releaseMetaOccupant(var0, var3, var1);
      }
   }

   private static void releaseMetaOccupant(BaseVehicle var0, NPCVehicleDriver.MetaOccupant var1, NPCVehicleDriver.MetaDriveState var2) {
      try {
         if (var0.getSeat(var1.character) >= 0) {
            var0.exitRSync(var1.character);
         }
      } catch (Throwable var5) {
      }

      if (var1.character instanceof IsoNPC) {
         IsoNPC var3 = (IsoNPC)var1.character;
         var3.setX(var2.metaX);
         var3.setY(var2.metaY);
         var3.setZ(var2.metaZ);
         var3.setPhaseSuspended(false);
         var3.setBlockMovement(false);
         var3.setIgnoreMovement(false);
         var3.setDoRender(true);
         NPCData var4 = var3.getNPCData();
         if (var4 != null) {
            var4.vehicleSeat = -1;
         }

         NPCManager.getInstance().ensureWorldReady(var3);
      }
   }

   private static void resuspendMetaOccupants(BaseVehicle var0, NPCVehicleDriver.MetaDriveState var1) {
      for (NPCVehicleDriver.MetaOccupant var3 : var1.metaOccupants) {
         try {
            if (var0.getSeat(var3.character) >= 0) {
               var0.exitRSync(var3.character);
            }
         } catch (Throwable var5) {
         }

         suspendMetaOccupant(var3, var1);
      }
   }

   private static boolean waitingForVehiclePhysics(IsoPlayer var0, Object var1) {
      try {
         BaseVehicle var2 = var1 instanceof BaseVehicle ? (BaseVehicle)var1 : null;
         if (var0 != null && !var0.isDead() && !var0.isLocalPlayer() && var2 != null && var2.isOperational() && var2.getController() == null) {
            repairOccupantVehicle(var0);
            return true;
         } else {
            return false;
         }
      } catch (Throwable var3) {
         return false;
      }
   }

   private static void applyDriverControls(NPCVehicleDriver.DriveOrder var0, IsoPlayer var1, float var2, boolean var3, boolean var4, boolean var5, long var6) {
      if (var0 != null) {
         var0.recordAppliedControls(var2, var3, var4, var5, var6);
      }

      VehicleAccess.applyDriverControls(var1, var2, var3, var4, var5);
   }

   static String turnaroundEligibility(boolean var0, boolean var1, boolean var2, float var3) {
      if (!var0) {
         return "target_not_behind";
      } else if (var1) {
         return "obstacle_avoidance_active";
      } else if (var2) {
         return "invalid_chunk_ahead";
      } else {
         return var3 >= 12.0F ? "speed_too_high" : "eligible";
      }
   }

   private static boolean isRealObstacleAvoidance(VehicleObstacleScanner.Result var0, VehicleTrajectoryPlanner.Result var1) {
      if (var1 == null || !var1.avoiding) {
         return false;
      } else if (var0 == null || !var0.blocked) {
         return false;
      } else if (var0.kind == VehicleObstacleScanner.Kind.VEHICLE
         || var0.kind == VehicleObstacleScanner.Kind.CHARACTER
         || var0.kind == VehicleObstacleScanner.Kind.ZOMBIE) {
         return true;
      } else if (var0.kind == VehicleObstacleScanner.Kind.ROAD_EDGE) {
         return false;
      } else {
         return var0.kind != VehicleObstacleScanner.Kind.SOLID && var0.kind != VehicleObstacleScanner.Kind.INVALID_CHUNK
            ? false
            : var0.stopNow || var0.distance <= 6.5F;
      }
   }

   private static boolean shouldApplyLocalPlanSpeedCap(VehicleObstacleScanner.Result var0, VehicleTrajectoryPlanner.Result var1, boolean var2, boolean var3) {
      if (var1 == null || var1.speedCap <= 0.0F) {
         return false;
      } else {
         return !var2 && !var3 ? shouldApplyObstacleSpeedCap(var0) : true;
      }
   }

   static boolean usePointObstacleCandidate(VehicleObstacleScanner.Kind var0, boolean var1) {
      return var1 || var0 != VehicleObstacleScanner.Kind.VEHICLE;
   }

   private static boolean shouldApplyObstacleSpeedCap(VehicleObstacleScanner.Result var0) {
      if (var0 == null || !var0.blocked || var0.speedCap <= 0.0F) {
         return false;
      } else if (var0.hasAvoidance) {
         return true;
      } else if (var0.kind == VehicleObstacleScanner.Kind.VEHICLE) {
         return var0.distance <= 36.0F;
      } else if (var0.kind == VehicleObstacleScanner.Kind.CHARACTER || var0.kind == VehicleObstacleScanner.Kind.ZOMBIE) {
         return var0.distance <= (var0.kind == VehicleObstacleScanner.Kind.ZOMBIE ? 30.0F : 24.0F);
      } else if (var0.kind == VehicleObstacleScanner.Kind.ROAD_EDGE) {
         return var0.distance <= 4.0F;
      } else if (var0.kind == VehicleObstacleScanner.Kind.SOLID) {
         return staticObstacleSpeedCapRequired(var0.stopNow, var0.localPassageImpossible, var0.distance);
      } else {
         return var0.kind != VehicleObstacleScanner.Kind.INVALID_CHUNK ? false : var0.stopNow || var0.distance <= 6.5F;
      }
   }

   static boolean staticObstacleSpeedCapRequired(boolean var0, boolean var1, float var2) {
      return var0 || var1 || var2 <= 6.5F;
   }

   static boolean blockedRouteNeedsGlobalReplan(
      boolean var0, VehicleObstacleScanner.Kind var1, boolean var2, boolean var3, boolean var4, boolean var5, boolean var6, long var7, long var9, long var11
   ) {
      return blockedRouteNeedsGlobalReplan(var0, var1, var2, var3, var4, var5, var6, Float.POSITIVE_INFINITY, var7, var9, var11);
   }

   static boolean blockedRouteNeedsGlobalReplan(
      boolean var0,
      VehicleObstacleScanner.Kind var1,
      boolean var2,
      boolean var3,
      boolean var4,
      boolean var5,
      boolean var6,
      float var7,
      long var8,
      long var10,
      long var12
   ) {
      if (var2 && !var3 && (!var4 || var5) && (var5 || var6 || var1 == VehicleObstacleScanner.Kind.VEHICLE && var7 <= 14.0F)) {
         if (var1 != VehicleObstacleScanner.Kind.VEHICLE && var1 != VehicleObstacleScanner.Kind.SOLID) {
            return false;
         } else {
            return var0 && !var5 ? false : var8 > 0L && var12 - var8 >= (var0 ? 1100L : 450L) && var12 - var10 >= 1100L;
         }
      } else {
         return false;
      }
   }

   static boolean obstacleChallengesCommittedBypass(boolean var0, VehicleObstacleScanner.Kind var1, boolean var2) {
      return var2 && (!var0 || var1 != VehicleObstacleScanner.Kind.ROAD_EDGE);
   }

   static boolean recentlyReleasedObstacleMatches(
      VehicleObstacleScanner.Kind var0,
      float var1,
      float var2,
      float var3,
      long var4,
      VehicleObstacleScanner.Kind var6,
      boolean var7,
      float var8,
      float var9,
      float var10,
      long var11
   ) {
      if (!var7 || var0 == null || var0 == VehicleObstacleScanner.Kind.NONE || var11 > var4) {
         return false;
      } else if (var6 == VehicleObstacleScanner.Kind.ROAD_EDGE) {
         return true;
      } else if (var6 != var0) {
         return false;
      } else {
         float var13 = var8 - var1;
         float var14 = var9 - var2;
         float var15 = Math.max(2.5F, Math.max(0.5F, var3) + Math.max(0.5F, var10) + 0.75F);
         return var13 * var13 + var14 * var14 <= var15 * var15;
      }
   }

   private static float mergeSpeedCap(float var0, float var1) {
      if (!(var1 <= 0.0F) && Float.isFinite(var1)) {
         return var0 > 0.0F ? Math.min(var0, var1) : var1;
      } else {
         return var0;
      }
   }

   static boolean shouldUseTrackedPivot(boolean var0, boolean var1, float var2) {
      return var0 && var1 && Float.isFinite(var2) && var2 > TRACKED_PIVOT_ANGLE_RADIANS;
   }

   static float trackedTurnSpeedCap(float var0) {
      if (!Float.isFinite(var0) || var0 <= Math.toRadians(15.0)) {
         return 0.0F;
      } else if (var0 <= Math.toRadians(40.0)) {
         return 12.0F;
      } else {
         return var0 <= Math.toRadians(70.0) ? 8.0F : 5.0F;
      }
   }

   static float offRoadSpeedCap(float var0, boolean var1) {
      if (var1 || !Float.isFinite(var0) || var0 >= Math.toRadians(50.0)) {
         return 15.0F;
      } else {
         return var0 >= Math.toRadians(25.0) ? 22.0F : 28.0F;
      }
   }

   static float trackedCruiseSpeed(float var0, float var1, float var2) {
      float var3 = Float.isFinite(var0) && var0 > 0.0F ? var0 : 12.0F;
      return Math.min(var2, Math.max(6.0F, var3 * var1));
   }

   private static float steeringForSigned(float var0, float var1) {
      float var2;
      if (var1 < Math.toRadians(3.0)) {
         var2 = 0.0F;
      } else {
         var2 = clamp(var1 / (float)Math.toRadians(52.0), 0.0F, 1.0F);
      }

      return var0 < 0.0F ? -var2 : var2;
   }

   private static float turnDemandFromCurve(NPCVehicleDriver.CurvePreview var0, float var1, float var2) {
      float var3 = Math.max(var0.maxAngle, Math.max(var1, var2));
      if (var0.curvature > 0.055F) {
         var3 = Math.max(var3, var0.totalAngle);
      } else if (var0.curvature > 0.035F) {
         var3 = Math.max(var3, var0.totalAngle * 0.65F);
      }

      if (var0.curvature > 0.16F) {
         var3 = Math.max(var3, (float)Math.toRadians(70.0));
      } else if (var0.curvature > 0.115F) {
         var3 = Math.max(var3, (float)Math.toRadians(58.0));
      } else if (var0.curvature > 0.075F) {
         var3 = Math.max(var3, (float)Math.toRadians(44.0));
      } else if (var0.curvature > 0.06F) {
         var3 = Math.max(var3, (float)Math.toRadians(40.0));
      }

      return var3;
   }

   static float semanticHandoffLeadDistance(float var0) {
      float var1 = VehicleDrivePath.lookaheadDistance(var0);
      float var2 = clamp(Math.max(0.0F, var0) / 3.6F * 0.35F, 2.0F, 8.0F);
      return var1 + var2 + 4.0F;
   }

   static boolean semanticHandoffReached(float var0, float var1, float var2) {
      return var1 > 0.0F && var0 >= var1 - semanticHandoffLeadDistance(var2);
   }

   static boolean externalRouteUpgradeAllowed(boolean var0, float var1) {
      return !var0 && Math.abs(var1) <= ROUTE_UPGRADE_MAX_YAW_RAD_PER_SEC;
   }

   static float leftLaneGuideX(float var0, float var1, float var2, VehicleAccess.VehicleGeometry var3) {
      return VehicleDrivingLine.guideX(var0, var1, var2, var3);
   }

   static float leftLaneGuideY(float var0, float var1, float var2, VehicleAccess.VehicleGeometry var3) {
      return VehicleDrivingLine.guideY(var0, var1, var2, var3);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   private static float angleBetween(float var0, float var1, float var2, float var3) {
      return (float)Math.acos(clamp(var0 * var2 + var1 * var3, -1.0F, 1.0F));
   }

   private static float vehicleHeading(Object var0) {
      Vector3f var1 = VehicleAccess.getForwardVector(var0);
      return var1 != null ? (float)Math.atan2(var1.z, var1.x) : Float.NaN;
   }

   private static float angleDifference(float var0, float var1) {
      float var2 = Math.abs(var0 - var1) % (float) (Math.PI * 2);
      return var2 > Math.PI ? (float) (Math.PI * 2) - var2 : var2;
   }

   private static final class ClosestRoutePoint {
      final float x;
      final float y;
      final float z;
      final float tangentX;
      final float tangentY;
      final int segmentStartIndex;
      final int segmentEndIndex;
      final float routeDistance;

      ClosestRoutePoint(float var1, float var2, float var3, float var4, float var5, int var6, int var7, float var8) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.tangentX = var4;
         this.tangentY = var5;
         this.segmentStartIndex = var6;
         this.segmentEndIndex = var7;
         this.routeDistance = var8;
      }
   }

   private static final class CurvePreview {
      static final NPCVehicleDriver.CurvePreview NONE = new NPCVehicleDriver.CurvePreview(0.0F, 0.0F, 0.0F, 34.0F, false);
      final float maxAngle;
      final float totalAngle;
      final float curvature;
      final float distanceToTurn;
      final boolean junction;

      CurvePreview(float var1, float var2, float var3, float var4) {
         this(var1, var2, var3, var4, false);
      }

      CurvePreview(float var1, float var2, float var3, float var4, boolean var5) {
         this.maxAngle = var1;
         this.totalAngle = var2;
         this.curvature = var3;
         this.distanceToTurn = var4;
         this.junction = var5;
      }
   }

   private static final class Direction2 {
      final float x;
      final float y;

      Direction2(float var1, float var2) {
         this.x = var1;
         this.y = var2;
      }

      boolean isValid() {
         return this.x * this.x + this.y * this.y > 0.001F;
      }
   }

   private static enum DriveMode {
      NORMAL,
      BRAKE_TO_REVERSE,
      REVERSING;
   }

   private static final class DriveOrder {
      VehicleRoadPath.Route route;
      VehicleRoadPath.Route globalIntent;
      VehicleRoadPath.Route shadowRoute;
      VehiclePathFollower pathFollower;
      VehicleSpeedController speedController;
      final VehicleRecoveryGate recoveryGate = new VehicleRecoveryGate();
      final VehicleBypassRecoveryGate bypassRecoveryGate = new VehicleBypassRecoveryGate();
      final VehicleBypassState bypassState = new VehicleBypassState();
      final VehicleTurnaroundManeuver turnaroundManeuver = new VehicleTurnaroundManeuver();
      final NPCVehicleDriver.MetaDriveState meta = new NPCVehicleDriver.MetaDriveState();
      float requestedX;
      float requestedY;
      float requestedZ;
      final VehicleAccess.VehicleGeometry vehicleGeometry;
      NPCVehicleDriver.FollowState follow;
      NPCVehicleDriver.SpeedMode speedMode;
      int waypointIndex;
      float routeProgress;
      float verifiedMetaDistance;
      boolean hasRouteProgress;
      NPCVehicleDriver.DriveMode mode = NPCVehicleDriver.DriveMode.NORMAL;
      long modeStartedMs;
      long lastEngineTryMs;
      long lastReplanMs;
      long recoveryCooldownUntilMs;
      long lastMovementCheckMs;
      long lastMovingMs;
      float lastMoveX;
      float lastMoveY;
      float lastSteering;
      boolean hasLastSteering;
      float lastHeadingRad;
      float yawRateRadPerSec;
      long lastHeadingMs;
      boolean hasLastHeading;
      long turnCommitUntilMs;
      float reverseSteeringBias = 0.75F;
      boolean bypassReverseRecovery;
      boolean turnaroundReverseRecovery;
      boolean stuckReverseRecovery;
      float reverseStartX;
      float reverseStartY;
      float stuckReverseRequiredDistance;
      float stuckRecoveryBlockerX;
      float stuckRecoveryBlockerY;
      float stuckRecoveryBlockerZ;
      float stuckRecoveryBlockerRadius = 0.5F;
      boolean stuckRecoveryBlockerObserved;
      String stuckRecoverySource = "none";
      long lastStuckReverseScanMs;
      float failedBypassX;
      float failedBypassY;
      float failedBypassZ;
      float failedBypassRadius;
      float forwardTurnaroundSteeringBias = 0.85F;
      float avoidanceX;
      float avoidanceY;
      float avoidanceZ;
      long obstacleBlockedSinceMs;
      long lastBlockageReplanMs;
      VehicleObstacleScanner.Result localDetourObstacle;
      VehicleObstacleScanner.Result corridorObstacle;
      VehicleObstacleScanner.Result heldStaticStop;
      VehicleRoadPath.Route heldStaticStopRoute;
      long heldStaticStopMs;
      float heldStaticStopX;
      float heldStaticStopY;
      VehicleObstacleScanner.Result retryDetourObstacle;
      VehicleLocalAccessPlanner.Search localDetourSearch;
      VehicleRoadPath.Route localDetourSearchRoute;
      boolean localDetourCorridorSearch;
      int localDetourStage;
      float localDetourMinimumDistance;
      int localDetourJoinIndex;
      float localDetourSearchX;
      float localDetourSearchY;
      float localDetourJoinDistance;
      float localReverseEndDistance;
      long localReverseBlockedSinceMs;
      int blockedRouteAttempts;
      boolean blockedRouteReverseTried;
      boolean routeBlocked;
      float blockedRouteStartX = Float.NaN;
      float blockedRouteStartY = Float.NaN;
      VehicleObstacleScanner.Kind releasedObstacleKind = VehicleObstacleScanner.Kind.NONE;
      float releasedObstacleX;
      float releasedObstacleY;
      float releasedObstacleRadius;
      long releasedObstacleUntilMs;
      VehicleRouteBlockage activeRouteBlockage;
      VehicleObstacleScanner.Kind lastObstacleKind = VehicleObstacleScanner.Kind.NONE;
      NPCVehicleDriver.ClosestRoutePoint lastClosestRoutePoint;
      VehicleSpeedController.Decision lastSpeedDecision;
      float lastExternalSpeedCap;
      boolean lastWrongWay;
      boolean lastHardStop;
      boolean lastForceCoast;
      VehicleObstacleScanner.Result lastObstacleResult;
      VehicleObstacleScanner.Result lastObstacleSnapshotIdentity;
      int obstacleSnapshotId;
      boolean lastAvoidingObstacle;
      boolean lastLocalPlanAvoiding;
      boolean lastLocalPlanBlockedAhead;
      float lastLocalPlanSpeedCap;
      boolean hasLastControlTarget;
      float lastControlTargetX;
      float lastControlTargetY;
      float lastControlTargetZ;
      float lastAppliedControlSteering;
      boolean lastAppliedControlForward;
      boolean lastAppliedControlBackward;
      boolean lastAppliedControlBrake;
      long lastAppliedControlMs;
      VehicleBypassTrajectory lastTelemetryTrajectoryIdentity;
      int bypassTrajectorySequence;
      int activeBypassTrajectoryId;
      boolean arrivalResolved;
      long arrivalWaitStartedMs;
      long lastArrivalAccessTryMs;
      VehicleLocalAccessPlanner.Search arrivalSearch;
      VehicleLocalAccessPlanner.Search pendingDirectSearch;
      float pendingDirectX;
      float pendingDirectY;
      VehicleRoadPath.Route arrivalSearchRoute;
      boolean arrivalSearchFromCurrent;
      float arrivalSearchX;
      float arrivalSearchY;
      long lastSemanticUpgradeTryMs;
      VehicleTurnaroundPlanner.Decision lastTurnaroundDecision;
      long lastTurnaroundDecisionMs;
      boolean lastTurnaroundCandidate;
      String lastTurnaroundEligibility = "not_evaluated";
      int lastTurnaroundPreferredSide;
      String lastTurnaroundAction = "none";
      long lastTurnaroundEventMs;
      int turnaroundAttemptSequence;
      int activeTurnaroundAttemptId;
      long turnaroundAttemptStartedMs;
      float lastTurnaroundReverseDistance;
      float lastTurnaroundReverseRequiredDistance;
      boolean lastTurnaroundReverseClear = true;

      DriveOrder(
         VehicleRoadPath.Route var1,
         VehicleRoadPath.Route var2,
         VehicleRoadPath.Route var3,
         float var4,
         float var5,
         float var6,
         NPCVehicleDriver.SpeedMode var7,
         VehicleAccess.VehicleGeometry var8
      ) {
         this.route = var1;
         this.globalIntent = var2;
         this.shadowRoute = var3;
         this.requestedX = var4;
         this.requestedY = var5;
         this.requestedZ = var6;
         this.speedMode = var7 != null ? var7 : NPCVehicleDriver.SpeedMode.MAX;
         this.vehicleGeometry = var8 != null ? var8 : VehicleAccess.getVehicleGeometry(null);
         this.pathFollower = new VehiclePathFollower(var1, this.vehicleGeometry, VehicleRoadGraphShadow.junctionsAlong(var1));
         this.speedController = new VehicleSpeedController(this.pathFollower.drivePath());
         this.arrivalResolved = NPCVehicleDriver.arrivalRouteResolved(var1, var4, var5, var6);
      }

      boolean reachedRequestedLocation(IsoPlayer var1) {
         Object var2 = VehicleAccess.getCurrentVehicle(var1);
         if (!this.meta.metaActive && var2 == null) {
            return false;
         } else {
            float var3 = this.meta.metaActive ? this.meta.metaX : VehicleAccess.getVehicleX(var2);
            float var4 = this.meta.metaActive ? this.meta.metaY : VehicleAccess.getVehicleY(var2);
            return this.arrivalResolved
               && Float.isFinite(var3)
               && Float.isFinite(var4)
               && this.route != null
               && this.route.reachesDestination
               && this.localReverseEndDistance <= 0.0F
               && (this.route == null || this.route.totalLength <= 4.0F || this.routeProgress >= this.route.totalLength - 4.0F)
               && NPCVehicleDriver.requestedLocationReached(var3, var4, this.requestedX, this.requestedY);
         }
      }

      int advancePendingDirect(Object var1, float var2, float var3, float var4, float var5, long var6) {
         if (var5 > 1.5F) {
            return 0;
         } else {
            Vector3f var8 = VehicleAccess.getForwardVector(var1);
            if (var8 == null) {
               return -1;
            } else {
               float var9 = (float)Math.sqrt(var8.x * var8.x + var8.z * var8.z);
               if (var9 < 0.001F) {
                  return -1;
               } else {
                  float var10 = var8.x / var9;
                  float var11 = var8.z / var9;
                  if (NPCVehicleDriver.distanceSquared(var2, var3, this.pendingDirectX, this.pendingDirectY) > 0.64000005F) {
                     this.pendingDirectSearch = VehicleLocalAccessPlanner.beginLoadedPointSearch(
                        var1, var2, var3, this.requestedX, this.requestedY, this.requestedZ, var10, var11, this.vehicleGeometry, 0.25F, Float.NaN, Float.NaN
                     );
                     this.pendingDirectX = var2;
                     this.pendingDirectY = var3;
                  }

                  if (this.pendingDirectSearch != null && !this.pendingDirectSearch.advance(64)) {
                     return 0;
                  } else {
                     VehicleLocalAccessPlanner.Path var12 = this.pendingDirectSearch != null ? this.pendingDirectSearch.result : null;
                     this.pendingDirectSearch = null;
                     VehicleRoadPath.Route var13 = VehicleLocalAccessPlanner.localRoute(var12, this.vehicleGeometry);
                     if (var13 != null && VehicleLocalAccessPlanner.validateLoaded(var1, var12, this.vehicleGeometry)) {
                        this.globalIntent = var13;
                        this.shadowRoute = null;
                        this.adoptRoute(var13, var6);
                        this.localReverseEndDistance = var12.reversePrefixLength;
                        return 1;
                     } else {
                        NPCVehicleDriver.DriveOrder var14 = NPCVehicleDriver.createRoadDriveOrder(
                           var1, var2, var3, var4, var10, var11, this.requestedX, this.requestedY, this.requestedZ, this.vehicleGeometry, this.speedMode
                        );
                        if (var14 == null) {
                           return -1;
                        } else {
                           this.globalIntent = var14.globalIntent;
                           this.shadowRoute = var14.shadowRoute;
                           this.adoptRoute(var14.route, var6);
                           this.localReverseEndDistance = var14.localReverseEndDistance;
                           return 1;
                        }
                     }
                  }
               }
            }
         }
      }

      NPCVehicleDriver.FollowDecision updateFollow(Object var1, float var2, float var3, float var4, float var5, long var6) {
         NPCVehicleDriver.FollowState var8 = this.follow;
         if (var8 == null) {
            return null;
         } else if (var1 == var8.followerVehicle && var8.leader != null && !var8.leader.isDead()) {
            Object var9 = VehicleAccess.getCurrentVehicle(var8.leader);
            if ((var9 == null || var9 == var8.leaderVehicle) && VehicleAccess.isDriver(var8.leader, var8.leaderVehicle)) {
               float var10 = VehicleAccess.getVehicleX(var8.leaderVehicle);
               float var11 = VehicleAccess.getVehicleY(var8.leaderVehicle);
               float var12 = VehicleAccess.getVehicleZ(var8.leaderVehicle);
               if (!NPCVehicleDriver.finitePoint(var10, var11, var12)) {
                  return NPCVehicleDriver.FollowDecision.DRIVE;
               } else {
                  float var13 = Math.abs(VehicleAccess.getSpeedKmh(var8.leaderVehicle));
                  VehicleAccess.VehicleGeometry var14 = VehicleAccess.getVehicleGeometry(var8.leaderVehicle);
                  float var15 = NPCVehicleDriver.convoyDesiredGap(this.vehicleGeometry.halfLength, var14.halfLength, Math.max(var5, var13));
                  float var16 = (float)Math.sqrt(NPCVehicleDriver.distanceSquared(var2, var3, var10, var11));
                  var8.observeLeaderMotion(var10, var11);
                  NPCVehicleDriver.RoutePose var17 = NPCVehicleDriver.convoyRoadTarget(
                     NPCVehicleDriver.ORDERS.get(var8.leader), var8, var8.leaderVehicle, var10, var11, var12, var13
                  );
                  float var18 = var17.x;
                  float var19 = var17.y;
                  float var20 = var17.z;
                  float var21 = NPCVehicleDriver.distanceSquared(var8.routeTargetX, var8.routeTargetY, var18, var19);
                  float var22 = this.distanceSqToFinalWaypoint(var2, var3);
                  VehicleRoadPath.Waypoint var23 = this.finalWaypoint();
                  NPCVehicleDriver.Direction2 var24 = NPCVehicleDriver.routeEndDirection(this.route);
                  float var25 = var23 != null ? (var23.x - var2) * var24.x + (var23.y - var3) * var24.y : Float.MAX_VALUE;
                  long var26 = var6 - var8.lastRetargetAttemptMs;
                  if (NPCVehicleDriver.convoyShouldRetarget(var26, var21, var22)) {
                     var8.lastRetargetAttemptMs = var6;
                     if (this.retargetFollowRoad(var2, var3, var4, var18, var19, var20, var6)) {
                        var8.routeTargetX = var18;
                        var8.routeTargetY = var19;
                        var8.routeTargetZ = var20;
                        var23 = this.finalWaypoint();
                        var24 = NPCVehicleDriver.routeEndDirection(this.route);
                        var25 = var23 != null ? (var23.x - var2) * var24.x + (var23.y - var3) * var24.y : Float.MAX_VALUE;
                     }
                  }

                  float var28 = this.vehicleGeometry.halfLength + var14.halfLength + 2.0F;
                  float var29 = var16;
                  if (this.hasRouteProgress && this.pathFollower != null && !this.pathFollower.isEmpty()) {
                     VehicleDrivePath.Projection var30 = this.pathFollower.drivePath().project(var10, var11, 0.0F, false, 0.0F, 0);
                     if (var30 != null) {
                        var29 = NPCVehicleDriver.convoyProjectedGap(this.routeProgress, var30.routeDistance, var30.lateralDistance, var16);
                     }
                  }

                  boolean var34 = NPCVehicleDriver.convoyShouldBrake(var29, var15, var28, var13, var5) || var16 <= var28 + 1.0F;
                  boolean var31 = !var34 && var29 < var15;
                  return new NPCVehicleDriver.FollowDecision(
                     false,
                     var34,
                     var31,
                     NPCVehicleDriver.convoySpeedCap(var29, var15, var13),
                     var29,
                     var15,
                     var13,
                     NPCVehicleDriver.convoyEndpointExpired(var25, var13)
                  );
               }
            } else {
               return NPCVehicleDriver.FollowDecision.CANCEL;
            }
         } else {
            return NPCVehicleDriver.FollowDecision.CANCEL;
         }
      }

      private boolean retargetFollowRoad(float var1, float var2, float var3, float var4, float var5, float var6, long var7) {
         this.requestedX = var4;
         this.requestedY = var5;
         this.requestedZ = var6;
         this.activeRouteBlockage = null;
         boolean var9 = this.hasLastSteering;
         float var10 = this.lastSteering;
         boolean var11 = this.refreshRoute(var1, var2, var3, var7, true, true);
         if (var11 && var9) {
            this.lastSteering = var10;
            this.hasLastSteering = true;
            if (this.pathFollower != null) {
               this.pathFollower.recordExternalSteering(var10, var7);
            }
         }

         return var11;
      }

      private void anchorMetaRoute() {
         NPCVehicleDriver.ClosestRoutePoint var1 = this.closestRoutePoint(this.meta.metaX, this.meta.metaY);
         this.meta.metaRouteDistance = var1 != null ? var1.routeDistance : 0.0F;
         this.meta.metaRouteSegment = var1 != null ? var1.segmentStartIndex : 0;
         this.meta.metaVerifiedLimitDistance = this.meta.metaRouteDistance;
         this.meta.metaDestinationReached = false;
         this.routeProgress = this.meta.metaRouteDistance;
         this.hasRouteProgress = true;
         this.waypointIndex = Math.max(0, Math.min(this.meta.metaRouteSegment + 1, this.route.size() - 1));
      }

      void tryAttachArrival(Object var1, long var2) {
         if (!this.arrivalResolved && this.route != null && this.route.size() >= 2) {
            if (VehicleLocalAccessPlanner.destinationLoaded(this.requestedX, this.requestedY, this.requestedZ)) {
               VehicleRoadPath.Waypoint var4 = this.finalWaypoint();
               if (var4 != null) {
                  if (NPCVehicleDriver.arrivalRouteResolved(this.route, this.requestedX, this.requestedY, this.requestedZ)) {
                     this.arrivalResolved = true;
                  } else {
                     if (this.arrivalSearch != null && this.arrivalSearchRoute != this.route) {
                        this.arrivalSearch = null;
                     }

                     if (this.arrivalSearch == null) {
                        if (var2 - this.lastArrivalAccessTryMs < 1800L) {
                           return;
                        }

                        this.lastArrivalAccessTryMs = var2;
                        float var5 = VehicleAccess.getVehicleX(var1);
                        float var6 = VehicleAccess.getVehicleY(var1);
                        float var7 = VehicleAccess.getVehicleZ(var1);
                        this.arrivalSearchFromCurrent = Math.abs(var7 - this.requestedZ) < 0.5F
                           && Math.abs(VehicleAccess.getSpeedKmh(var1)) <= 1.5F
                           && NPCVehicleDriver.distanceSquared(var5, var6, var4.x, var4.y) <= 36.0F;
                        NPCVehicleDriver.Direction2 var8 = NPCVehicleDriver.routeEndDirection(this.route);
                        float var9 = this.arrivalSearchFromCurrent ? var5 : VehicleDrivingLine.bodyCenterX(var4.x, var8.x, var8.y, this.vehicleGeometry);
                        float var10 = this.arrivalSearchFromCurrent ? var6 : VehicleDrivingLine.bodyCenterY(var4.y, var8.x, var8.y, this.vehicleGeometry);
                        Vector3f var11 = VehicleAccess.getForwardVector(var1);
                        float var12 = this.arrivalSearchFromCurrent && var11 != null ? var11.x : var8.x;
                        float var13 = this.arrivalSearchFromCurrent && var11 != null ? var11.z : var8.y;
                        this.arrivalSearch = VehicleLocalAccessPlanner.beginLoadedPointSearch(
                           var1,
                           var9,
                           var10,
                           this.requestedX,
                           this.requestedY,
                           this.requestedZ,
                           var12,
                           var13,
                           this.vehicleGeometry,
                           0.25F,
                           Float.NaN,
                           Float.NaN
                        );
                        this.arrivalSearchRoute = this.route;
                        this.arrivalSearchX = var9;
                        this.arrivalSearchY = var10;
                        if (this.arrivalSearch == null) {
                           return;
                        }
                     }

                     if (this.arrivalSearchFromCurrent
                        && NPCVehicleDriver.distanceSquared(
                              VehicleAccess.getVehicleX(var1), VehicleAccess.getVehicleY(var1), this.arrivalSearchX, this.arrivalSearchY
                           )
                           > 0.64000005F) {
                        this.arrivalSearch = null;
                     } else if (this.arrivalSearch.advance(64)) {
                        VehicleLocalAccessPlanner.Path var14 = this.arrivalSearch.result;
                        this.arrivalSearch = null;
                        if (var14 != null && VehicleLocalAccessPlanner.validateLoaded(var1, var14, this.vehicleGeometry)) {
                           if (this.arrivalSearchFromCurrent) {
                              VehicleRoadPath.Route var16 = VehicleLocalAccessPlanner.localRoute(var14, this.vehicleGeometry);
                              if (var16 != null && this.adoptRoute(var16, var2)) {
                                 this.localReverseEndDistance = var14.reversePrefixLength;
                              } else if (NPCVehicleDriver.distanceSquared(this.arrivalSearchX, this.arrivalSearchY, this.requestedX, this.requestedY)
                                 <= 0.0625F) {
                                 this.adoptRoute(VehicleRoadPath.Route.direct(this.requestedX, this.requestedY, this.requestedZ, false), var2);
                              }
                           } else if (!(var14.reversePrefixLength > 0.1F)) {
                              VehicleRoadPath.Route var15 = VehicleLocalAccessPlanner.append(this.route, var14, true, this.vehicleGeometry);
                              if (this.globalIntent != null && this.globalIntent.size() >= 2) {
                                 VehicleRoadPath.Waypoint var17 = this.globalIntent.get(this.globalIntent.size() - 1);
                                 if (NPCVehicleDriver.distanceSquared(var17.x, var17.y, var4.x, var4.y) <= 0.0625F) {
                                    this.globalIntent = VehicleLocalAccessPlanner.append(this.globalIntent, var14, true, this.vehicleGeometry);
                                 }
                              }

                              this.adoptRoute(var15, var2);
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      VehicleRoadPath.Waypoint finalWaypoint() {
         return this.route != null && !this.route.isEmpty() ? this.route.get(this.route.size() - 1) : null;
      }

      NPCVehicleDriver.SteeringTarget nextFallbackTarget() {
         VehicleRoadPath.Waypoint var1 = this.route != null && !this.route.isEmpty()
            ? this.route.get(Math.min(this.waypointIndex + 1, this.route.size() - 1))
            : null;
         return var1 != null ? new NPCVehicleDriver.SteeringTarget(var1.x, var1.y, var1.z) : null;
      }

      NPCVehicleDriver.SteeringTarget roadRecoveryTarget(float var1, float var2, float var3, NPCVehicleDriver.SteeringTarget var4) {
         NPCVehicleDriver.ClosestRoutePoint var5 = this.closestRoutePoint(var1, var2);
         if (var5 == null) {
            return var4;
         } else {
            float var6 = var5.x - var1;
            float var7 = var5.y - var2;
            float var8 = (float)Math.sqrt(var6 * var6 + var7 * var7);
            if (var8 > 1.4F) {
               float var9 = this.inLocalCorridor(var1, var2, var3)
                  ? NPCVehicleDriver.clamp(2.5F + var8 * 0.4F, 3.0F, 5.0F)
                  : NPCVehicleDriver.clamp(4.5F + var8 * 1.35F, 5.0F, 13.0F);
               NPCVehicleDriver.SteeringTarget var10 = this.routeTargetAtDistance(var5.routeDistance + var9, var5.segmentStartIndex);
               return var10 != null ? var10 : new NPCVehicleDriver.SteeringTarget(var5.x, var5.y, var5.z);
            } else {
               return var4 != null ? var4 : new NPCVehicleDriver.SteeringTarget(var5.x, var5.y, var5.z);
            }
         }
      }

      private NPCVehicleDriver.SteeringTarget routeTargetAtDistance(float var1, int var2) {
         VehicleDrivePath.Sample var3 = this.pathFollower != null ? this.pathFollower.sample(var1, var2) : null;
         return var3 != null ? new NPCVehicleDriver.SteeringTarget(var3.x, var3.y, var3.z) : null;
      }

      void updateObstacle(VehicleObstacleScanner.Result var1, long var2, float var4, float var5, float var6, float var7, float var8, float var9) {
         if (this.mode != NPCVehicleDriver.DriveMode.NORMAL) {
            this.bypassState.clear();
         } else {
            float var10 = this.lastClosestRoutePoint != null ? this.lastClosestRoutePoint.tangentX : var8;
            float var11 = this.lastClosestRoutePoint != null ? this.lastClosestRoutePoint.tangentY : var9;
            if (this.bypassState.shouldReturnToLane(var4, var5, var10, var11, this.vehicleGeometry.halfLength)) {
               this.rememberReleasedObstacle(var2);
               this.bypassState.clear();
               this.obstacleBlockedSinceMs = 0L;
               this.lastObstacleKind = VehicleObstacleScanner.Kind.NONE;
               this.lastMovingMs = var2;
            }

            this.bypassState.update(var4, var5, var6, var7, var10, var11, this.routeProgress, this.vehicleGeometry.halfLength, var2);
            if (this.isRecentlyReleasedObstacle(var1, var2)) {
               this.obstacleBlockedSinceMs = 0L;
               this.lastObstacleKind = VehicleObstacleScanner.Kind.NONE;
            } else if (var1 != null && var1.blocked) {
               if (this.obstacleBlockedSinceMs == 0L || this.lastObstacleKind != var1.kind) {
                  this.obstacleBlockedSinceMs = var2;
                  this.lastObstacleKind = var1.kind;
               }

               boolean var12 = this.bypassState.matches(var1.kind, var1.blockerX, var1.blockerY, var1.blockerRadius);
               if (var1.dynamic && var1.stopNow && !var1.hasAvoidance && !var12) {
                  this.bypassState.clear();
               }

               if (var1.dynamic && !var1.hasAvoidance) {
                  this.lastMovingMs = var2;
               }

               if (var1.hasAvoidance) {
                  float var13 = var1.avoidX - var6;
                  float var14 = var1.avoidY - var7;
                  if (!(var13 * var13 + var14 * var14 < 1.0F)) {
                     this.avoidanceX = var1.avoidX;
                     this.avoidanceY = var1.avoidY;
                     this.avoidanceZ = var1.avoidZ;
                     this.bypassState
                        .observe(
                           var1.kind,
                           var1.avoidanceSide,
                           var1.avoidanceOffset,
                           var1.blockerX,
                           var1.blockerY,
                           var1.blockerRadius,
                           var1.speedCap,
                           var1.avoidanceForward,
                           this.routeProgress,
                           var2,
                           var1.avoidanceTrajectory,
                           var1.avoidanceOffRoadRatio
                        );
                     this.lastMovingMs = var2;
                  }
               }
            } else {
               this.obstacleBlockedSinceMs = 0L;
               this.lastObstacleKind = VehicleObstacleScanner.Kind.NONE;
            }
         }
      }

      VehicleObstacleScanner.Result stabilizeStaticStop(VehicleObstacleScanner.Result var1, float var2, float var3, long var4) {
         if (var1 != null
            && var1.blocked
            && !var1.dynamic
            && var1.stopNow
            && (var1.kind == VehicleObstacleScanner.Kind.VEHICLE || var1.kind == VehicleObstacleScanner.Kind.SOLID)
            && !this.isRecentlyReleasedObstacle(var1, var4)) {
            this.heldStaticStop = var1;
            this.heldStaticStopRoute = this.route;
            this.heldStaticStopMs = var4;
            this.heldStaticStopX = var2;
            this.heldStaticStopY = var3;
            return var1;
         } else if (this.heldStaticStop != null
            && NPCVehicleDriver.retainStaticStop(
               this.heldStaticStopMs,
               var4,
               NPCVehicleDriver.distanceSquared(var2, var3, this.heldStaticStopX, this.heldStaticStopY),
               this.route == this.heldStaticStopRoute,
               var1 != null && var1.stopNow,
               var1 != null && var1.dynamic
            )
            && !this.isRecentlyReleasedObstacle(this.heldStaticStop, var4)) {
            return this.heldStaticStop;
         } else {
            this.heldStaticStop = null;
            return var1;
         }
      }

      VehicleObstacleScanner.Result filterReleasedObstacle(VehicleObstacleScanner.Result var1, long var2) {
         return this.isRecentlyReleasedObstacle(var1, var2) ? VehicleObstacleScanner.Result.clear() : var1;
      }

      private void rememberReleasedObstacle(long var1) {
         this.releasedObstacleKind = this.bypassState.kind();
         this.releasedObstacleX = this.bypassState.blockerX();
         this.releasedObstacleY = this.bypassState.blockerY();
         this.releasedObstacleRadius = this.bypassState.blockerRadius();
         boolean var3 = this.releasedObstacleKind == VehicleObstacleScanner.Kind.ZOMBIE || this.releasedObstacleKind == VehicleObstacleScanner.Kind.CHARACTER;
         this.releasedObstacleUntilMs = var1 + (var3 ? 1100L : 3200L);
         DebugLog.log(
            String.format(
               Locale.ROOT,
               "[NPCFW][Vehicle] bypass released after clearance kind=%s block=(%.1f,%.1f,r=%.1f)",
               this.releasedObstacleKind,
               this.releasedObstacleX,
               this.releasedObstacleY,
               this.releasedObstacleRadius
            )
         );
      }

      private boolean isRecentlyReleasedObstacle(VehicleObstacleScanner.Result var1, long var2) {
         return var1 != null
            && NPCVehicleDriver.recentlyReleasedObstacleMatches(
               this.releasedObstacleKind,
               this.releasedObstacleX,
               this.releasedObstacleY,
               this.releasedObstacleRadius,
               this.releasedObstacleUntilMs,
               var1.kind,
               var1.blocked,
               var1.blockerX,
               var1.blockerY,
               var1.blockerRadius,
               var2
            );
      }

      NPCVehicleDriver.SteeringTarget avoidanceTarget(float var1, float var2, float var3, long var4) {
         if (!this.bypassState.active()) {
            return null;
         } else {
            VehicleDrivePath.Sample var6 = this.bypassState.trajectoryTarget(var3, var1, var2);
            if (var6 != null) {
               return new NPCVehicleDriver.SteeringTarget(var6.x, var6.y, var6.z);
            } else {
               float var7 = NPCVehicleDriver.clamp(7.0F + var3 * 0.16F, 8.0F, 17.0F);
               int var8 = this.lastClosestRoutePoint != null ? this.lastClosestRoutePoint.segmentStartIndex : 0;
               VehicleDrivePath.Sample var9 = this.pathFollower != null ? this.pathFollower.sample(this.routeProgress + var7, var8) : null;
               if (var9 == null) {
                  return new NPCVehicleDriver.SteeringTarget(this.avoidanceX, this.avoidanceY, this.avoidanceZ);
               } else {
                  float var10 = this.bypassState.side() * this.bypassState.offset(this.routeProgress + var7);
                  return new NPCVehicleDriver.SteeringTarget(var9.x - var9.tangentY * var10, var9.y + var9.tangentX * var10, var9.z);
               }
            }
         }
      }

      float activeObstacleSpeedCap(VehicleObstacleScanner.Result var1, long var2) {
         if (this.bypassState.active()) {
            float var4 = this.activeAvoidanceSpeedCap(var2);
            if (this.bypassState.hasCommittedTrajectory() && var1 != null && var1.kind == VehicleObstacleScanner.Kind.ROAD_EDGE) {
               return var4;
            } else {
               boolean var5 = var1 != null && this.bypassState.matches(var1.kind, var1.blockerX, var1.blockerY, var1.blockerRadius);
               return !var5 && NPCVehicleDriver.shouldApplyObstacleSpeedCap(var1) ? NPCVehicleDriver.mergeSpeedCap(var4, var1.speedCap) : var4;
            }
         } else {
            return NPCVehicleDriver.shouldApplyObstacleSpeedCap(var1) ? var1.speedCap : this.activeAvoidanceSpeedCap(var2);
         }
      }

      float activeAvoidanceSpeedCap(long var1) {
         return this.bypassState.speedCap(this.routeProgress);
      }

      VehicleBypassTrajectory activeBypassTrajectory() {
         return this.bypassState.trajectory();
      }

      int avoidanceSideToAvoid(long var1) {
         return this.bypassRecoveryGate.sideToAvoid(var1);
      }

      VehicleBypassRecoveryGate.Action observeBypassRecovery(boolean var1, boolean var2, float var3, long var4) {
         return this.bypassRecoveryGate
            .observe(
               this.bypassState.trajectory(), this.bypassState.active(), var1, var2, var3, this.bypassState.trajectoryProgress(), this.bypassState.side(), var4
            );
      }

      boolean obstacleBlocksCommittedBypass(VehicleObstacleScanner.Result var1) {
         return var1 != null && var1.blocked
            ? NPCVehicleDriver.obstacleChallengesCommittedBypass(this.bypassState.hasCommittedTrajectory(), var1.kind, var1.blocked)
            : false;
      }

      void abandonFailedBypass(Object var1, VehicleObstacleScanner.Result var2, long var3) {
         if (this.bypassState.active()) {
            this.failedBypassX = this.bypassState.blockerX();
            this.failedBypassY = this.bypassState.blockerY();
            this.failedBypassZ = var2 != null && var2.blocked && this.bypassState.matches(var2.kind, var2.blockerX, var2.blockerY, var2.blockerRadius)
               ? var2.blockerZ
               : 0.0F;
            this.failedBypassRadius = this.bypassState.blockerRadius();
         } else if (var2 != null && var2.blocked) {
            this.failedBypassX = var2.blockerX;
            this.failedBypassY = var2.blockerY;
            this.failedBypassZ = var2.blockerZ;
            this.failedBypassRadius = var2.blockerRadius;
         } else {
            this.failedBypassX = 0.0F;
            this.failedBypassY = 0.0F;
            this.failedBypassZ = 0.0F;
            this.failedBypassRadius = 0.5F;
         }

         this.bypassState.clear();
         VehicleObstacleScanner.invalidate(var1);
         if (this.speedController != null) {
            this.speedController.reset();
         }

         this.lastMovingMs = var3;
      }

      boolean refreshRouteAfterBypassFailure(float var1, float var2, float var3, long var4) {
         float var6 = Math.max(2.0F, Math.max(0.5F, this.failedBypassRadius) + this.vehicleGeometry.sweptHalfWidth + 0.85F);
         this.activeRouteBlockage = new VehicleRouteBlockage(
            this.failedBypassX, this.failedBypassY, Math.abs(this.failedBypassZ - var3) <= 0.75F ? this.failedBypassZ : var3, var6
         );
         boolean var7 = this.refreshRoute(var1, var2, var3, var4, true, true);
         DebugLog.log(
            String.format(
               Locale.ROOT,
               "[NPCFW][Vehicle] bypass-recovery global-replan=%s block=(%.1f,%.1f,r=%.1f)",
               var7 ? "ok" : "failed",
               this.activeRouteBlockage.x,
               this.activeRouteBlockage.y,
               this.activeRouteBlockage.radius
            )
         );
         return var7;
      }

      boolean shouldReplanBlockedRoute(VehicleObstacleScanner.Result var1, long var2) {
         return var1 != null
            && NPCVehicleDriver.blockedRouteNeedsGlobalReplan(
               this.bypassState.hasCommittedTrajectory(),
               var1.kind,
               var1.blocked,
               var1.dynamic,
               var1.hasAvoidance,
               var1.stopNow,
               var1.localPassageImpossible,
               var1.distance,
               this.obstacleBlockedSinceMs,
               this.lastBlockageReplanMs,
               var2
            );
      }

      boolean beginLocalDetour(VehicleObstacleScanner.Result var1, float var2, float var3, long var4) {
         if (var1 != null && var1.blocked && !var1.dynamic && this.route != null && this.route.size() >= 2) {
            if (!Float.isFinite(this.blockedRouteStartX)
               || NPCVehicleDriver.distanceSquared(var2, var3, this.blockedRouteStartX, this.blockedRouteStartY) > 64.0F) {
               this.blockedRouteAttempts = 0;
               this.blockedRouteReverseTried = false;
               this.blockedRouteStartX = var2;
               this.blockedRouteStartY = var3;
            }

            if (this.blockedRouteAttempts >= 3) {
               return false;
            } else {
               this.blockedRouteAttempts++;
               this.corridorObstacle = null;
               this.localDetourObstacle = var1;
               this.localDetourSearch = null;
               this.localDetourSearchRoute = null;
               this.localDetourCorridorSearch = false;
               this.localDetourJoinIndex = -1;
               this.lastBlockageReplanMs = var4;
               this.bypassState.clear();
               DebugLog.log(
                  String.format(Locale.ROOT, "[NPCFW][Vehicle] local-detour start kind=%s block=(%.1f,%.1f)", var1.kind, var1.blockerX, var1.blockerY)
               );
               return true;
            }
         } else {
            return false;
         }
      }

      boolean retryLocalDetourAfterReverse(float var1, float var2, long var3) {
         VehicleObstacleScanner.Result var5 = this.retryDetourObstacle;
         this.retryDetourObstacle = null;
         return this.beginLocalDetour(var5, var1, var2, var3);
      }

      boolean beginCorridorContinuation(float var1, float var2, long var3) {
         return this.beginLocalDetour(this.corridorObstacle, var1, var2, var3);
      }

      void clearLocalDetourSearch() {
         this.localDetourObstacle = null;
         this.localDetourSearch = null;
         this.localDetourSearchRoute = null;
         this.localDetourCorridorSearch = false;
      }

      int advanceLocalDetour(Object var1, float var2, float var3, float var4, float var5, float var6, long var7) {
         if (this.localDetourSearch != null && NPCVehicleDriver.distanceSquared(var2, var3, this.localDetourSearchX, this.localDetourSearchY) > 0.64000005F) {
            this.localDetourSearch = null;
            this.localDetourCorridorSearch = false;
         }

         if (this.localDetourSearch == null) {
            this.localDetourSearchRoute = NPCVehicleDriver.detourGoalRoute(this.route, this.globalIntent);
            float var9 = this.routeProgress;
            if (this.localDetourSearchRoute != this.route) {
               VehicleDrivePath.Projection var10 = VehicleDrivePath.fromRoute(this.localDetourSearchRoute).project(var2, var3, 0.0F, false, 0.0F, 0);
               if (var10 != null && var10.lateralDistance < 24.0F) {
                  var9 = var10.routeDistance;
               } else {
                  this.localDetourSearchRoute = this.route;
               }
            }

            float var17 = Math.max(
               28.0F, this.localDetourObstacle.distance + this.localDetourObstacle.blockerRadius * 2.0F + this.vehicleGeometry.halfLength + 8.0F
            );
            if (Float.isFinite(this.localDetourObstacle.hardObstacleMaxForward)) {
               var17 = Math.max(var17, this.localDetourObstacle.hardObstacleMaxForward + this.vehicleGeometry.halfLength + 8.0F);
            }

            this.localDetourMinimumDistance = Math.min(this.localDetourSearchRoute.totalLength, var9 + var17);
            this.localDetourStage = 0;
            if (!this.beginDetourStage(var1, var2, var3, var4, var5, var6)) {
               DebugLog.log(
                  String.format(Locale.ROOT, "[NPCFW][Vehicle] local-detour no-search-goal start=(%.1f,%.1f) progress=%.1f", var2, var3, this.routeProgress)
               );
               this.clearLocalDetourSearch();
               return -1;
            }
         }

         if (!this.localDetourSearch.advance(256)) {
            return 0;
         } else {
            VehicleLocalAccessPlanner.Search var16 = this.localDetourSearch;
            VehicleLocalAccessPlanner.Path var18 = var16.result;
            this.localDetourJoinIndex = var16.joinedRouteIndex;
            float var11 = var16.joinedRouteDistance;
            this.localDetourSearch = null;
            DebugLog.log(
               String.format(
                  Locale.ROOT,
                  "[NPCFW][Vehicle] local-detour search=%s kind=%s states=%d join=%d start=(%.1f,%.1f)",
                  var18 != null ? "found" : "failed",
                  NPCVehicleDriver.DETOUR_STAGES[this.localDetourStage - 1],
                  var16.searched,
                  this.localDetourJoinIndex,
                  this.localDetourSearchX,
                  this.localDetourSearchY
               )
            );
            boolean var12 = var18 != null && VehicleLocalAccessPlanner.validateLoaded(var1, var18, this.vehicleGeometry);
            if (var18 != null && !var12) {
               DebugLog.log(
                  String.format(
                     Locale.ROOT,
                     "[NPCFW][Vehicle] local-detour rejected by pose validation points=%d corridor=%s",
                     var18.points.size(),
                     this.localDetourCorridorSearch
                  )
               );
            }

            if (var12) {
               VehicleObstacleScanner.Result var13 = this.localDetourObstacle;
               VehicleRoadPath.Route var14 = this.localDetourCorridorSearch
                  ? VehicleLocalAccessPlanner.forwardCorridorRoute(var18, this.vehicleGeometry)
                  : VehicleLocalAccessPlanner.splice(this.localDetourSearchRoute, var18, var11, this.vehicleGeometry);
               boolean var15 = VehicleLocalAccessPlanner.followedLoaded(var1, var14, var18, this.vehicleGeometry, var2, var3, (float)Math.atan2(var6, var5));
               if (var15 && this.adoptRoute(var14, var7)) {
                  this.corridorObstacle = !var14.snappedToRoad && !var14.reachesDestination ? var13 : null;
                  this.activeRouteBlockage = new VehicleRouteBlockage(
                     var13.blockerX, var13.blockerY, var13.blockerZ, Math.max(2.0F, var13.blockerRadius + this.vehicleGeometry.sweptHalfWidth + 0.65F)
                  );
                  this.localDetourJoinDistance = var14.snappedToRoad ? var14.guidedPrefixLength : 0.0F;
                  this.localReverseEndDistance = var18.reversePrefixLength;
                  this.clearLocalDetourSearch();
                  DebugLog.log(
                     String.format(
                        Locale.ROOT, "[NPCFW][Vehicle] local-detour committed length=%.1f join=%d", this.localDetourJoinDistance, this.localDetourJoinIndex
                     )
                  );
                  return 1;
               }

               DebugLog.log(
                  String.format(
                     Locale.ROOT,
                     "[NPCFW][Vehicle] local-detour rejected stage=%s corridor=%s",
                     var14 == null ? "splice" : (!var15 ? "driven-body" : "adopt"),
                     this.localDetourCorridorSearch
                  )
               );
            }

            if (this.beginDetourStage(var1, var2, var3, var4, var5, var6)) {
               return 0;
            } else {
               this.clearLocalDetourSearch();
               return -1;
            }
         }
      }

      private boolean beginDetourStage(Object var1, float var2, float var3, float var4, float var5, float var6) {
         float var7 = VehicleLocalAccessPlanner.detourPlanningHalfWidth(this.vehicleGeometry);

         while (this.localDetourStage < NPCVehicleDriver.DETOUR_STAGES.length) {
            String var8 = NPCVehicleDriver.DETOUR_STAGES[this.localDetourStage++];
            VehicleLocalAccessPlanner.Search var9 = "join".equals(var8)
               ? VehicleLocalAccessPlanner.beginLoadedRouteJoinSearch(
                  var1, var2, var3, var4, var5, var6, this.vehicleGeometry, this.localDetourSearchRoute, this.localDetourMinimumDistance, var7
               )
               : VehicleLocalAccessPlanner.beginLoadedForwardCorridorSearch(
                  var1,
                  var2,
                  var3,
                  var4,
                  var5,
                  var6,
                  this.vehicleGeometry,
                  this.localDetourSearchRoute,
                  "near".equals(var8) ? Math.max(0.0F, this.localDetourMinimumDistance - 16.0F) : this.localDetourMinimumDistance,
                  var7
               );
            if (var9 != null && !var9.done) {
               var9.maxStates = 12000;
               this.localDetourSearch = var9;
               this.localDetourCorridorSearch = !"join".equals(var8);
               this.localDetourSearchX = var2;
               this.localDetourSearchY = var3;
               return true;
            }
         }

         return false;
      }

      void finishPlannedReverse(long var1) {
         float var3 = this.localReverseEndDistance;
         VehicleRoadPath.Route var4 = VehicleLocalAccessPlanner.dropPrefix(this.route, var3);
         float var5 = Math.max(0.0F, this.localDetourJoinDistance - var3);
         this.localReverseEndDistance = 0.0F;
         this.localReverseBlockedSinceMs = 0L;
         VehicleObstacleScanner.Result var6 = this.corridorObstacle;
         if (var4 != null && this.adoptRoute(var4, var1)) {
            this.localDetourJoinDistance = var5;
            this.corridorObstacle = var6;
         } else {
            this.routeProgress = this.route.totalLength;
            this.hasRouteProgress = true;
         }
      }

      boolean refreshRouteAvoiding(Object var1, VehicleObstacleScanner.Result var2, float var3, float var4, float var5, float var6, float var7, long var8) {
         if (var2 == null) {
            return false;
         } else {
            this.clearLocalDetourSearch();
            this.lastBlockageReplanMs = var8;
            float var10 = Math.max(2.0F, var2.blockerRadius + this.vehicleGeometry.sweptHalfWidth + 0.65F);
            this.activeRouteBlockage = new VehicleRouteBlockage(var2.blockerX, var2.blockerY, var2.blockerZ, var10);
            NPCVehicleDriver.DriveOrder var11 = NPCVehicleDriver.createRoadDriveOrder(
               var1,
               var3,
               var4,
               var5,
               var6,
               var7,
               this.requestedX,
               this.requestedY,
               this.requestedZ,
               this.vehicleGeometry,
               this.speedMode,
               this.activeRouteBlockage
            );
            boolean var12 = var11 != null
               && NPCVehicleDriver.blockedRerouteAllowed(var11.route, this.activeRouteBlockage, var3, var4, var6, var7)
               && NPCVehicleDriver.blockedRerouteReasonable(Math.max(0.0F, this.route.totalLength - this.routeProgress), var11.route.totalLength)
               && this.adoptRoute(var11.route, var8);
            if (var12) {
               this.globalIntent = var11.globalIntent;
               this.shadowRoute = var11.shadowRoute;
               this.localReverseEndDistance = var11.localReverseEndDistance;
            }

            DebugLog.log(
               String.format(
                  Locale.ROOT,
                  "[NPCFW][Vehicle] blocked-route replan=%s kind=%s block=(%.1f,%.1f,r=%.1f)",
                  var12 ? "ok" : "failed",
                  var2.kind,
                  this.activeRouteBlockage.x,
                  this.activeRouteBlockage.y,
                  this.activeRouteBlockage.radius
               )
            );
            return var12;
         }
      }

      VehicleSpeedController.Decision updateSpeedControl(float var1, float var2, float var3, float var4, boolean var5, boolean var6, long var7) {
         if (this.speedController == null) {
            this.speedController = new VehicleSpeedController(this.pathFollower.drivePath());
         }

         return this.speedController
            .update(this.routeProgress, var1, var2, var3, this.follow == null && this.route != null && this.route.reachesDestination, var4, var5, var6, var7);
      }

      void recordTelemetry(VehicleSpeedController.Decision var1, float var2, boolean var3, boolean var4, boolean var5) {
         this.lastSpeedDecision = var1;
         this.lastExternalSpeedCap = var2;
         this.lastWrongWay = var3;
         this.lastHardStop = var4;
         this.lastForceCoast = var5;
      }

      void recordObstacleScan(VehicleObstacleScanner.Result var1) {
         if (var1 != this.lastObstacleSnapshotIdentity) {
            this.lastObstacleSnapshotIdentity = var1;
            this.obstacleSnapshotId++;
         }

         this.lastObstacleResult = var1;
         this.lastAvoidingObstacle = false;
         this.lastLocalPlanAvoiding = false;
         this.lastLocalPlanBlockedAhead = false;
         this.lastLocalPlanSpeedCap = 0.0F;
         this.hasLastControlTarget = false;
      }

      void recordObstaclePlan(NPCVehicleDriver.SteeringTarget var1, boolean var2, VehicleTrajectoryPlanner.Result var3) {
         this.lastAvoidingObstacle = var2;
         this.lastLocalPlanAvoiding = var3 != null && var3.avoiding;
         this.lastLocalPlanBlockedAhead = var3 != null && var3.blockedAhead;
         this.lastLocalPlanSpeedCap = var3 != null ? var3.speedCap : 0.0F;
         this.hasLastControlTarget = var1 != null;
         if (var1 != null) {
            this.lastControlTargetX = var1.x;
            this.lastControlTargetY = var1.y;
            this.lastControlTargetZ = var1.z;
         }
      }

      void recordAppliedControls(float var1, boolean var2, boolean var3, boolean var4, long var5) {
         this.lastAppliedControlSteering = var1;
         this.lastAppliedControlForward = var2;
         this.lastAppliedControlBackward = var3;
         this.lastAppliedControlBrake = var4;
         this.lastAppliedControlMs = var5;
      }

      NPCVehicleDriver.Telemetry telemetry() {
         VehicleBypassTrajectory var1 = this.bypassState.trajectory();
         if (var1 != this.lastTelemetryTrajectoryIdentity) {
            this.lastTelemetryTrajectoryIdentity = var1;
            this.activeBypassTrajectoryId = var1 != null ? ++this.bypassTrajectorySequence : 0;
         }

         return new NPCVehicleDriver.Telemetry(this);
      }

      private String recoveryState() {
         String var1 = this.bypassRecoveryGate.state();
         return !"ready".equals(var1) ? var1 : this.recoveryGate.state();
      }

      void observeRecoveryInput(boolean var1, float var2, long var3) {
         this.recoveryGate.observe(var1, var2, this.routeProgress, var3);
      }

      boolean hasFailedForwardAttempt(long var1) {
         return this.recoveryGate.hasFailedForwardAttempt(var1);
      }

      boolean shouldReplanBeforeRecovery() {
         return this.recoveryGate.shouldReplanFirst();
      }

      void markRecoveryReplanAttempted() {
         this.recoveryGate.markReplanAttempted();
      }

      boolean canReverseAfterReplan() {
         return this.recoveryGate.canReverse();
      }

      void updateTurnCommitment(long var1) {
         if (this.pathFollower != null && this.pathFollower.junctionTurnCommitted()) {
            this.turnCommitUntilMs = Math.max(this.turnCommitUntilMs, var1 + 900L);
         }

         NPCVehicleDriver.CurvePreview var3 = this.previewCurve();
         float var4 = NPCVehicleDriver.turnDemandFromCurve(var3, this.upcomingTurnAngle(), 0.0F);
         if (var4 > Math.toRadians(48.0) && var3.distanceToTurn < 20.0F) {
            long var5 = var4 > Math.toRadians(72.0) ? 2500L : 1600L;
            this.turnCommitUntilMs = Math.max(this.turnCommitUntilMs, var1 + var5);
         }
      }

      boolean isTurnCommitted(long var1) {
         return var1 < this.turnCommitUntilMs;
      }

      float junctionSpeedCap(float var1, float var2) {
         return this.pathFollower != null ? this.pathFollower.junctionSpeedCap(var1, var2) : 0.0F;
      }

      boolean shouldWaitForObstacle(VehicleObstacleScanner.Result var1, long var2) {
         if (var1 == null || !var1.blocked) {
            return false;
         } else if (var1.kind == VehicleObstacleScanner.Kind.ZOMBIE) {
            return var1.stopNow && !var1.hasAvoidance;
         } else if (var1.kind == VehicleObstacleScanner.Kind.ROAD_EDGE) {
            return false;
         } else if (var1.dynamic) {
            return true;
         } else {
            return var1.kind == VehicleObstacleScanner.Kind.INVALID_CHUNK
               ? true
               : var1.stopNow && this.obstacleBlockedSinceMs > 0L && var2 - this.obstacleBlockedSinceMs < 2800L;
         }
      }

      boolean canCrawlPastObstacle(VehicleObstacleScanner.Result var1, VehicleTrajectoryPlanner.Result var2, long var3) {
         if (var1 == null || !var1.blocked) {
            return false;
         } else if (var1.kind == VehicleObstacleScanner.Kind.INVALID_CHUNK) {
            return false;
         } else if (var1.kind == VehicleObstacleScanner.Kind.SOLID) {
            return false;
         } else if (var1.kind == VehicleObstacleScanner.Kind.ROAD_EDGE) {
            return false;
         } else if (var1.kind == VehicleObstacleScanner.Kind.ZOMBIE) {
            return var1.hasAvoidance;
         } else if (var1.hasAvoidance) {
            return true;
         } else {
            return var2 != null && var2.avoiding && var2.speedCap > 0.0F
               ? NPCVehicleDriver.isRealObstacleAvoidance(var1, var2)
               : this.obstacleBlockedSinceMs > 0L && var3 - this.obstacleBlockedSinceMs > 3200L && var1.distance > 1.6F && var1.speedCap > 0.0F;
         }
      }

      NPCVehicleDriver.Direction2 scanDirection(float var1, float var2, NPCVehicleDriver.SteeringTarget var3) {
         float var4 = var3 != null ? var3.x - var1 : 0.0F;
         float var5 = var3 != null ? var3.y - var2 : 0.0F;
         float var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
         if (var6 > 0.001F) {
            var4 /= var6;
            var5 /= var6;
         }

         NPCVehicleDriver.ClosestRoutePoint var7 = this.lastClosestRoutePoint;
         if (var7 != null) {
            var4 = var4 * 0.72F + var7.tangentX * 0.28F;
            var5 = var5 * 0.72F + var7.tangentY * 0.28F;
            var6 = (float)Math.sqrt(var4 * var4 + var5 * var5);
            if (var6 > 0.001F) {
               var4 /= var6;
               var5 /= var6;
            }
         }

         if (var6 <= 0.001F && var7 != null) {
            var4 = var7.tangentX;
            var5 = var7.tangentY;
         }

         return new NPCVehicleDriver.Direction2(var4, var5);
      }

      void observeHeading(float var1, float var2, long var3) {
         if (this.hasLastHeading && var3 > this.lastHeadingMs && var3 - this.lastHeadingMs <= 500L && var2 > 2.0F) {
            float var5 = var1 - this.lastHeadingRad;

            while (var5 > Math.PI) {
               var5 -= (float) (Math.PI * 2);
            }

            while (var5 < -Math.PI) {
               var5 += (float) (Math.PI * 2);
            }

            float var6 = Math.max(0.001F, (float)(var3 - this.lastHeadingMs) / 1000.0F);
            float var7 = NPCVehicleDriver.clamp(var5 / var6, -4.0F, 4.0F);
            float var8 = NPCVehicleDriver.clamp(var6 * 8.0F, 0.12F, 0.45F);
            this.yawRateRadPerSec = this.yawRateRadPerSec + (var7 - this.yawRateRadPerSec) * var8;
         } else {
            this.yawRateRadPerSec = 0.0F;
         }

         this.lastHeadingRad = var1;
         this.lastHeadingMs = var3;
         this.hasLastHeading = true;
      }

      float clearRoadSteering(float var1, float var2, float var3, float var4, long var5) {
         float var7 = this.pathFollower != null
            ? this.pathFollower.steering(var1, var2, var3, var4, this.yawRateRadPerSec, var5)
            : VehiclePathFollower.desiredSteering(var1, var2);
         this.lastSteering = var7;
         this.hasLastSteering = true;
         return var7;
      }

      float externalTargetSteering(float var1, float var2, long var3) {
         var1 = this.smoothSteering(var1, var2);
         if (this.pathFollower != null) {
            this.pathFollower.recordExternalSteering(var1, var3);
         }

         return var1;
      }

      void recordAppliedSteering(float var1, long var2) {
         this.lastSteering = NPCVehicleDriver.clamp(var1, -1.0F, 1.0F);
         this.hasLastSteering = true;
         if (this.pathFollower != null) {
            this.pathFollower.recordExternalSteering(this.lastSteering, var2);
         }
      }

      NPCVehicleDriver.SteeringTarget lookaheadTarget(float var1, float var2, float var3) {
         if (this.route != null && !this.route.isEmpty()) {
            if (this.route.size() == 1) {
               this.lastClosestRoutePoint = null;
               VehicleRoadPath.Waypoint var7 = this.route.get(0);
               return new NPCVehicleDriver.SteeringTarget(var7.x, var7.y, var7.z);
            } else {
               VehicleDrivePath.Projection var4 = this.projectDrivePath(var1, var2);
               NPCVehicleDriver.ClosestRoutePoint var5 = this.closestFromProjection(var4);
               this.lastClosestRoutePoint = var5;
               if (var5 != null) {
                  this.waypointIndex = Math.max(this.waypointIndex, Math.min(var5.segmentEndIndex, this.route.size() - 1));
               }

               if (var5 == null) {
                  return this.nextFallbackTarget();
               } else {
                  VehicleDrivePath.Sample var6 = this.pathFollower != null
                     ? this.pathFollower
                        .lookahead(
                           var4,
                           var3,
                           this.inLocalCorridor(var1, var2, this.route.get(0).z)
                              ? NPCVehicleDriver.clamp(3.0F + var3 * 0.06F, 3.0F, 5.0F)
                              : Float.POSITIVE_INFINITY
                        )
                     : null;
                  return var6 != null
                     ? new NPCVehicleDriver.SteeringTarget(var6.x, var6.y, var6.z)
                     : this.routeTargetAtDistance(var5.routeDistance + VehicleDrivePath.lookaheadDistance(var3), var5.segmentStartIndex);
               }
            }
         } else {
            return null;
         }
      }

      boolean inLocalCorridor(float var1, float var2, float var3) {
         if (this.route == null) {
            return false;
         } else if ("local-access".equals(this.route.source)) {
            if (!VehicleRoadPath.isTrustedRoadPoint(var1, var2, var3)) {
               return true;
            } else {
               NPCVehicleDriver.RoutePose var4 = this.routePoseAtDistance(this.routeProgress + 5.0F, 0);
               return var4 != null && !VehicleRoadPath.isTrustedRoadPoint(var4.x, var4.y, var4.z);
            }
         } else {
            return this.routeProgress <= this.route.guidedPrefixLength + 1.0F
               && ("local-detour".equals(this.route.source) || "local-destination".equals(this.route.source));
         }
      }

      private NPCVehicleDriver.RoutePose routePoseAtDistance(float var1, int var2) {
         if (this.route != null && !this.route.isEmpty()) {
            if (this.route.size() != 1 && this.route.cumulativeDistances != null && this.route.cumulativeDistances.length != 0) {
               float var16 = NPCVehicleDriver.clamp(var1, 0.0F, this.route.totalLength);
               int var4 = Math.max(0, Math.min(var2, this.route.size() - 2));

               while (var4 > 0 && var16 < this.route.cumulativeDistances[var4]) {
                  var4--;
               }

               while (var4 < this.route.size() - 2 && var16 > this.route.cumulativeDistances[var4 + 1]) {
                  var4++;
               }

               VehicleRoadPath.Waypoint var5 = this.route.get(var4);
               VehicleRoadPath.Waypoint var6 = this.route.get(var4 + 1);
               float var7 = this.route.cumulativeDistances[var4];
               float var8 = this.route.cumulativeDistances[var4 + 1];
               float var9 = Math.max(0.001F, var8 - var7);
               float var10 = NPCVehicleDriver.clamp((var16 - var7) / var9, 0.0F, 1.0F);
               float var11 = var6.x - var5.x;
               float var12 = var6.y - var5.y;
               float var13 = (float)Math.sqrt(var11 * var11 + var12 * var12);
               float var14 = var13 > 0.001F ? var11 / var13 : 1.0F;
               float var15 = var13 > 0.001F ? var12 / var13 : 0.0F;
               return new NPCVehicleDriver.RoutePose(
                  var5.x + var11 * var10, var5.y + var12 * var10, var5.z + (var6.z - var5.z) * var10, var14, var15, var4, var16
               );
            } else {
               VehicleRoadPath.Waypoint var3 = this.route.get(this.route.size() - 1);
               return new NPCVehicleDriver.RoutePose(var3.x, var3.y, var3.z, 1.0F, 0.0F, 0, 0.0F);
            }
         } else {
            return null;
         }
      }

      private NPCVehicleDriver.Direction2 tangentAtDistance(float var1, int var2) {
         float var3 = NPCVehicleDriver.clamp(this.vehicleGeometry.wheelbase * 0.82F, 1.0F, 2.2F);
         NPCVehicleDriver.RoutePose var4 = this.routePoseAtDistance(var1 - var3, var2);
         NPCVehicleDriver.RoutePose var5 = this.routePoseAtDistance(var1 + var3, var2);
         if (var4 != null && var5 != null) {
            float var6 = var5.x - var4.x;
            float var7 = var5.y - var4.y;
            float var8 = (float)Math.sqrt(var6 * var6 + var7 * var7);
            if (var8 > 0.001F) {
               return new NPCVehicleDriver.Direction2(var6 / var8, var7 / var8);
            }
         }

         NPCVehicleDriver.RoutePose var9 = this.routePoseAtDistance(var1, var2);
         return var9 != null ? new NPCVehicleDriver.Direction2(var9.tangentX, var9.tangentY) : new NPCVehicleDriver.Direction2(1.0F, 0.0F);
      }

      private float signedRouteCurvatureAt(float var1) {
         if (this.route != null && this.route.size() >= 3) {
            float var2 = NPCVehicleDriver.clamp(this.vehicleGeometry.wheelbase * 0.9F, 1.05F, 2.5F);
            int var3 = this.lastClosestRoutePoint != null ? this.lastClosestRoutePoint.segmentStartIndex : this.waypointIndex;
            NPCVehicleDriver.RoutePose var4 = this.routePoseAtDistance(var1 - var2, var3);
            NPCVehicleDriver.RoutePose var5 = this.routePoseAtDistance(var1, var3);
            NPCVehicleDriver.RoutePose var6 = this.routePoseAtDistance(var1 + var2, var3);
            if (var4 != null && var5 != null && var6 != null) {
               float var7 = var5.x - var4.x;
               float var8 = var5.y - var4.y;
               float var9 = var6.x - var4.x;
               float var10 = var6.y - var4.y;
               float var11 = var6.x - var5.x;
               float var12 = var6.y - var5.y;
               float var13 = (float)Math.sqrt(var7 * var7 + var8 * var8);
               float var14 = (float)Math.sqrt(var9 * var9 + var10 * var10);
               float var15 = (float)Math.sqrt(var11 * var11 + var12 * var12);
               float var16 = var13 * var14 * var15;
               return var16 < 0.01F ? 0.0F : 2.0F * (var7 * var10 - var8 * var9) / var16;
            } else {
               return 0.0F;
            }
         } else {
            return 0.0F;
         }
      }

      float upcomingTurnAngle() {
         return this.route != null && this.route.size() >= 3 && this.waypointIndex > 0 && this.waypointIndex < this.route.size() - 1
            ? this.stableTurnAngleAt(this.waypointIndex)
            : 0.0F;
      }

      NPCVehicleDriver.CurvePreview previewCurve() {
         return this.previewCurve(34.0F, 12);
      }

      private NPCVehicleDriver.CurvePreview previewCurve(float var1, int var2) {
         if (this.route != null && this.route.size() >= 3) {
            int var3 = Math.max(1, Math.min(this.waypointIndex, this.route.size() - 2));
            int var4 = Math.min(this.route.size() - 2, var3 + var2);
            NPCVehicleDriver.Direction2 var5 = this.segmentTangent(var3 - 1);
            float var6 = this.lastClosestRoutePoint != null ? this.lastClosestRoutePoint.routeDistance : (this.hasRouteProgress ? this.routeProgress : 0.0F);
            float var7 = 0.0F;
            float var8 = 0.0F;
            float var9 = 0.0F;
            float var10 = 0.0F;
            float var11 = 0.0F;
            float var12 = 0.0F;
            float var13 = 0.0F;
            float var14 = 0.0F;
            float var15 = Float.MAX_VALUE;
            int var16 = 0;
            boolean var17 = false;

            for (int var18 = var3; var18 <= var4 && var7 < var1; var18++) {
               float var19 = this.waypointDistance(this.route.get(var18 - 1), this.route.get(var18));
               var7 += var19;
               NPCVehicleDriver.Direction2 var20 = this.segmentTangent(var18);
               float var21 = NPCVehicleDriver.angleBetween(var5.x, var5.y, var20.x, var20.y);
               float var22 = var5.x * var20.y - var5.y * var20.x;
               float var23 = this.signedRouteCurvatureAt(var6 + var7);
               float var24 = Math.abs(var23);
               int var25 = Math.abs(var22) > 0.001F ? (var22 < 0.0F ? -1 : 1) : (var23 < 0.0F ? -1 : (var23 > 0.0F ? 1 : 0));
               var10 = Math.max(var10, var21);
               if (!(var21 > Math.toRadians(1.25)) && !(var24 > 0.018F)) {
                  var12 += var19;
                  if (!var17 && var12 > 3.5F) {
                     var8 = 0.0F;
                     var13 = 0.0F;
                     var16 = 0;
                     var11 = var7;
                  } else if (var17 && var12 > 4.5F) {
                     break;
                  }
               } else {
                  if (var16 != 0 && var25 != 0 && var25 != var16) {
                     if (var17) {
                        break;
                     }

                     var8 = 0.0F;
                     var13 = 0.0F;
                     var11 = Math.max(0.0F, var7 - var19);
                  } else if (var16 == 0) {
                     var11 = Math.max(0.0F, var7 - var19);
                  }

                  if (var25 != 0) {
                     var16 = var25;
                  }

                  var8 += var21;
                  var13 = Math.max(var13, var24);
                  var9 = Math.max(var9, var8);
                  var12 = 0.0F;
               }

               if (var17 || !(var21 > Math.toRadians(24.0)) && !(var8 > Math.toRadians(31.0)) && !(var13 > 0.065F)) {
                  if (var17) {
                     var14 = Math.max(var14, var13);
                     if (var7 - var15 > 18.0F) {
                        break;
                     }
                  }
               } else {
                  var17 = true;
                  var15 = var11;
                  var14 = var13;
               }

               var5 = var20;
            }

            if (var15 == Float.MAX_VALUE) {
               var15 = var1;
               var14 = var13;
            }

            float var26 = Math.max(var9, var10);
            return new NPCVehicleDriver.CurvePreview(var26, var9, var14, var15);
         } else {
            return NPCVehicleDriver.CurvePreview.NONE;
         }
      }

      private float waypointDistance(VehicleRoadPath.Waypoint var1, VehicleRoadPath.Waypoint var2) {
         float var3 = var2.x - var1.x;
         float var4 = var2.y - var1.y;
         return (float)Math.sqrt(var3 * var3 + var4 * var4);
      }

      private float stableTurnAngleAt(int var1) {
         if (this.route != null && var1 > 0 && var1 < this.route.size() - 1) {
            float var2 = this.turnAngleAt(var1);
            NPCVehicleDriver.Direction2 var3 = this.smoothedTangent(Math.max(0, var1 - 2));
            NPCVehicleDriver.Direction2 var4 = this.smoothedTangent(var1);
            float var5 = NPCVehicleDriver.angleBetween(var3.x, var3.y, var4.x, var4.y);
            float var6 = this.waypointDistance(this.route.get(var1 - 1), this.route.get(var1));
            float var7 = this.waypointDistance(this.route.get(var1), this.route.get(var1 + 1));
            if (var6 < 2.2F && var7 < 2.2F && var5 < Math.toRadians(30.0)) {
               return var5;
            } else {
               return var5 > Math.toRadians(20.0) ? Math.max(var5, var2 * 0.55F) : var2;
            }
         } else {
            return 0.0F;
         }
      }

      private float turnAngleAt(int var1) {
         if (this.route != null && var1 > 0 && var1 < this.route.size() - 1) {
            VehicleRoadPath.Waypoint var2 = this.route.get(var1 - 1);
            VehicleRoadPath.Waypoint var3 = this.route.get(var1);
            VehicleRoadPath.Waypoint var4 = this.route.get(var1 + 1);
            float var5 = var3.x - var2.x;
            float var6 = var3.y - var2.y;
            float var7 = var4.x - var3.x;
            float var8 = var4.y - var3.y;
            float var9 = (float)Math.sqrt(var5 * var5 + var6 * var6);
            float var10 = (float)Math.sqrt(var7 * var7 + var8 * var8);
            if (!(var9 < 0.001F) && !(var10 < 0.001F)) {
               float var11 = NPCVehicleDriver.clamp(var5 / var9 * (var7 / var10) + var6 / var9 * (var8 / var10), -1.0F, 1.0F);
               return (float)Math.acos(var11);
            } else {
               return 0.0F;
            }
         } else {
            return 0.0F;
         }
      }

      void updateMovement(float var1, float var2, float var3, long var4) {
         if (this.lastMovementCheckMs == 0L) {
            this.lastMovementCheckMs = var4;
            this.lastMovingMs = var4;
            this.lastMoveX = var1;
            this.lastMoveY = var2;
         } else if (var4 - this.lastMovementCheckMs >= 300L) {
            float var6 = var1 - this.lastMoveX;
            float var7 = var2 - this.lastMoveY;
            if (var6 * var6 + var7 * var7 > 0.0036F || var3 > 1.1F) {
               this.lastMovingMs = var4;
            }

            this.lastMovementCheckMs = var4;
            this.lastMoveX = var1;
            this.lastMoveY = var2;
         }
      }

      boolean isStuck(long var1) {
         return this.lastMovingMs > 0L && var1 - this.lastMovingMs >= 1800L;
      }

      boolean canStartRecovery(long var1) {
         return this.mode == NPCVehicleDriver.DriveMode.NORMAL && var1 >= this.recoveryCooldownUntilMs;
      }

      float recoverySteeringPreference(float var1) {
         return this.lastAppliedControlForward && Math.abs(this.lastAppliedControlSteering) > 0.05F ? this.lastAppliedControlSteering : var1;
      }

      void rememberStuckRecovery(VehicleObstacleScanner.RecoveryPlan var1, float var2) {
         if (var1 != null && Float.isFinite(var1.blockerX) && Float.isFinite(var1.blockerY)) {
            this.stuckRecoveryBlockerX = var1.blockerX;
            this.stuckRecoveryBlockerY = var1.blockerY;
            this.stuckRecoveryBlockerZ = Math.abs(var1.blockerZ - var2) <= 0.75F ? var1.blockerZ : var2;
            this.stuckRecoveryBlockerRadius = Math.max(0.35F, var1.blockerRadius);
            this.stuckRecoveryBlockerObserved = var1.blockerObserved;
            this.stuckRecoverySource = var1.source;
         } else {
            this.stuckRecoverySource = "none";
            this.stuckRecoveryBlockerObserved = false;
         }
      }

      boolean refreshRouteAfterStuckRecovery(float var1, float var2, float var3, long var4, String var6) {
         boolean var7 = !"none".equals(this.stuckRecoverySource) && Float.isFinite(this.stuckRecoveryBlockerX) && Float.isFinite(this.stuckRecoveryBlockerY);
         if (var7) {
            float var8 = Math.max(1.65F, this.stuckRecoveryBlockerRadius + this.vehicleGeometry.sweptHalfWidth + 0.55F);
            this.activeRouteBlockage = new VehicleRouteBlockage(
               this.stuckRecoveryBlockerX,
               this.stuckRecoveryBlockerY,
               Math.abs(this.stuckRecoveryBlockerZ - var3) <= 0.75F ? this.stuckRecoveryBlockerZ : var3,
               var8
            );
         }

         boolean var9 = this.refreshRoute(var1, var2, var3, var4, true, true);
         if (var9 && ("reverse_complete".equals(var6) || "reverse_blocked".equals(var6))) {
            this.recoveryGate.markReverseStarted(this.routeProgress);
         }

         DebugLog.log(
            String.format(
               Locale.ROOT,
               "[NPCFW][Vehicle] stuck-recovery phase=%s replan=%s source=%s observed=%s block=(%.1f,%.1f,r=%.1f)",
               var6,
               var9 ? "ok" : "failed",
               this.stuckRecoverySource,
               this.stuckRecoveryBlockerObserved,
               this.activeRouteBlockage != null ? this.activeRouteBlockage.x : Float.NaN,
               this.activeRouteBlockage != null ? this.activeRouteBlockage.y : Float.NaN,
               this.activeRouteBlockage != null ? this.activeRouteBlockage.radius : 0.0F
            )
         );
         return var9;
      }

      void deferStuckRecovery(long var1) {
         this.recoveryCooldownUntilMs = var1 + 1500L;
         this.lastMovingMs = var1;
      }

      boolean isStuckReverseRecovery() {
         return this.stuckReverseRecovery;
      }

      boolean shouldScanStuckReverse(long var1) {
         if (var1 - this.lastStuckReverseScanMs < 100L) {
            return false;
         } else {
            this.lastStuckReverseScanMs = var1;
            return true;
         }
      }

      float stuckReverseSteering() {
         return this.reverseSteeringBias;
      }

      void prepareStuckReverse(long var1, VehicleObstacleScanner.RecoveryPlan var3, float var4, float var5) {
         this.bypassReverseRecovery = false;
         this.turnaroundReverseRecovery = false;
         this.stuckReverseRecovery = true;
         this.turnaroundManeuver.clear();
         this.recoveryGate.markReverseStarted(this.routeProgress);
         this.mode = NPCVehicleDriver.DriveMode.BRAKE_TO_REVERSE;
         this.modeStartedMs = var1;
         this.reverseStartX = var4;
         this.reverseStartY = var5;
         this.reverseSteeringBias = var3 != null ? NPCVehicleDriver.clamp(var3.steering, -0.82F, 0.82F) : 0.0F;
         this.stuckReverseRequiredDistance = var3 != null ? Math.max(1.0F, var3.reverseTravel) : 1.15F;
         this.lastStuckReverseScanMs = 0L;
      }

      void prepareBypassReverse(long var1, float var3, float var4, float var5) {
         this.bypassReverseRecovery = true;
         this.turnaroundReverseRecovery = false;
         this.stuckReverseRecovery = false;
         this.turnaroundManeuver.clear();
         this.mode = NPCVehicleDriver.DriveMode.BRAKE_TO_REVERSE;
         this.modeStartedMs = var1;
         this.reverseStartX = var4;
         this.reverseStartY = var5;
         this.reverseSteeringBias = Math.abs(var3) > 0.1F ? var3 : (this.bypassRecoveryGate.sideToAvoid(var1) > 0 ? 0.72F : -0.72F);
         this.reverseSteeringBias = NPCVehicleDriver.clamp(this.reverseSteeringBias, -0.82F, 0.82F);
      }

      void prepareTurnaroundReverse(long var1, int var3, float var4, float var5) {
         this.bypassReverseRecovery = false;
         this.turnaroundReverseRecovery = true;
         this.stuckReverseRecovery = false;
         this.mode = NPCVehicleDriver.DriveMode.BRAKE_TO_REVERSE;
         this.modeStartedMs = var1;
         this.reverseStartX = var4;
         this.reverseStartY = var5;
         this.reverseSteeringBias = var3 < 0 ? -0.78F : 0.78F;
         this.lastTurnaroundReverseDistance = 0.0F;
         this.lastTurnaroundReverseRequiredDistance = NPCVehicleDriver.clamp(this.vehicleGeometry.halfLength * 0.72F + 0.65F, 1.8F, 3.2F);
         this.lastTurnaroundReverseClear = true;
      }

      void beginReverse(long var1, float var3, float var4) {
         this.mode = NPCVehicleDriver.DriveMode.REVERSING;
         this.modeStartedMs = var1;
         if (this.turnaroundReverseRecovery) {
            this.recordTurnaroundEvent("reversing", var1);
            this.turnaroundManeuver.onReverseStarted(var4, var1);
         }

         if (!this.bypassReverseRecovery && !this.turnaroundReverseRecovery && !this.stuckReverseRecovery && Math.abs(var3) > 0.1F) {
            this.reverseSteeringBias = -var3;
         }
      }

      boolean canFinishReverse(float var1, float var2, long var3, float var5, float var6) {
         long var7 = var3 - this.modeStartedMs;
         if (var7 < 650L) {
            return false;
         } else if (this.bypassReverseRecovery) {
            float var14 = var5 - this.reverseStartX;
            float var16 = var6 - this.reverseStartY;
            float var18 = (float)Math.sqrt(var14 * var14 + var16 * var16);
            float var19 = NPCVehicleDriver.clamp(this.vehicleGeometry.halfLength + 0.9F, 2.4F, 4.5F);
            return var7 >= 2300L || var18 >= var19 && var2 < 7.0F;
         } else if (this.turnaroundReverseRecovery) {
            float var13 = var5 - this.reverseStartX;
            float var15 = var6 - this.reverseStartY;
            float var17 = (float)Math.sqrt(var13 * var13 + var15 * var15);
            float var12 = NPCVehicleDriver.clamp(this.vehicleGeometry.halfLength * 0.72F + 0.65F, 1.8F, 3.2F);
            this.lastTurnaroundReverseDistance = var17;
            this.lastTurnaroundReverseRequiredDistance = var12;
            return this.turnaroundManeuver.shouldFinishReverse(var1 > VehicleTurnaroundManeuver.EXIT_ANGLE_RADIANS, var17, var12, var2, var7);
         } else if (this.stuckReverseRecovery) {
            float var9 = var5 - this.reverseStartX;
            float var10 = var6 - this.reverseStartY;
            float var11 = (float)Math.sqrt(var9 * var9 + var10 * var10);
            return var7 >= 2300L || var11 >= this.stuckReverseRequiredDistance && var2 < 7.0F;
         } else {
            return var7 >= 2300L || var1 < Math.toRadians(68.0) && var2 < 5.0F;
         }
      }

      boolean finishRecovery(long var1) {
         boolean var3 = this.bypassReverseRecovery;
         boolean var4 = this.turnaroundReverseRecovery;
         boolean var5 = this.stuckReverseRecovery;
         this.bypassReverseRecovery = false;
         this.turnaroundReverseRecovery = false;
         this.stuckReverseRecovery = false;
         this.mode = NPCVehicleDriver.DriveMode.NORMAL;
         this.modeStartedMs = var1;
         this.recoveryCooldownUntilMs = var1 + 900L;
         this.lastMovingMs = var1;
         if (this.speedController != null) {
            this.speedController.reset();
         }

         if (var3) {
            this.bypassRecoveryGate.onReverseComplete();
         }

         if (var4) {
            this.turnaroundManeuver.onReverseComplete(var1);
         }

         return var5;
      }

      float reverseSteering(float var1) {
         if (!this.bypassReverseRecovery && !this.turnaroundReverseRecovery && !this.stuckReverseRecovery) {
            float var2 = Math.abs(var1) > 0.1F ? -var1 : this.reverseSteeringBias;
            if (Math.abs(var2) < 0.65F) {
               var2 = var2 < 0.0F ? -0.65F : 0.65F;
            }

            return NPCVehicleDriver.clamp(var2, -1.0F, 1.0F);
         } else {
            return NPCVehicleDriver.clamp(this.reverseSteeringBias, -0.82F, 0.82F);
         }
      }

      int preferredTurnaroundSide(float var1, float var2) {
         if (Math.abs(var1) > 0.12F) {
            return var1 < 0.0F ? -1 : 1;
         } else if (Math.abs(var2) > 0.08F) {
            return var2 < 0.0F ? -1 : 1;
         } else {
            return this.forwardTurnaroundSteeringBias < 0.0F ? -1 : 1;
         }
      }

      VehicleTurnaroundPlanner.Decision turnaroundDecision(
         IsoPlayer var1, Object var2, float var3, float var4, float var5, float var6, float var7, int var8, long var9
      ) {
         if (this.lastTurnaroundDecision != null && var9 - this.lastTurnaroundDecisionMs < 100L) {
            return this.lastTurnaroundDecision;
         } else {
            this.lastTurnaroundDecision = VehicleObstacleScanner.assessTurnaround(var1, var2, var3, var4, var5, var6, var7, var8);
            this.lastTurnaroundDecisionMs = var9;
            return this.lastTurnaroundDecision;
         }
      }

      boolean beginTurnaround(VehicleTurnaroundPlanner.Decision var1, float var2, float var3, long var4) {
         return this.turnaroundManeuver.begin(var1, var2, var3, this.vehicleGeometry, var4);
      }

      VehicleTurnaroundManeuver.Command updateTurnaround(VehicleTurnaroundPlanner.Decision var1, float var2, boolean var3, float var4, float var5, long var6) {
         return this.turnaroundManeuver.updateForward(var1, var2, var3, var4, var5, var6);
      }

      boolean turnaroundActive() {
         return this.turnaroundManeuver.active();
      }

      int turnaroundForwardSide() {
         return this.turnaroundManeuver.forwardSide();
      }

      int turnaroundCommittedReverseSide() {
         return this.turnaroundManeuver.reverseSide();
      }

      float turnaroundSpeedCap() {
         return this.turnaroundManeuver.speedCap();
      }

      float turnaroundForwardYaw() {
         return this.turnaroundManeuver.forwardRotation();
      }

      float turnaroundReverseYaw() {
         return this.turnaroundManeuver.reverseRotation();
      }

      void updateTurnaroundReverseHeading(float var1) {
         this.turnaroundManeuver.updateReverseHeading(var1);
      }

      String turnaroundAction(VehicleTurnaroundManeuver.Command var1) {
         if (var1 == null) {
            return "none";
         } else {
            switch (var1) {
               case FORWARD:
                  return this.turnaroundManeuver.forwardSide() < 0 ? "committed_forward_left" : "committed_forward_right";
               case START_REVERSE:
                  return "braking_for_committed_reverse";
               case BLOCKED:
                  return "committed_arc_blocked";
               case COMPLETE:
                  return "turnaround_complete";
               default:
                  return "none";
            }
         }
      }

      void recordTurnaroundEvaluation(boolean var1, String var2, int var3, VehicleTurnaroundPlanner.Decision var4, String var5, long var6) {
         if (var1 && !this.lastTurnaroundCandidate && !this.turnaroundReverseRecovery) {
            this.activeTurnaroundAttemptId = ++this.turnaroundAttemptSequence;
            this.turnaroundAttemptStartedMs = var6;
         }

         this.lastTurnaroundCandidate = var1;
         this.lastTurnaroundEligibility = var2 != null ? var2 : "unknown";
         this.lastTurnaroundPreferredSide = var3 < 0 ? -1 : (var3 > 0 ? 1 : 0);
         if (var4 != null && var4.measured) {
            this.lastTurnaroundDecision = var4;
         }

         this.lastTurnaroundAction = var5 != null ? var5 : "none";
         this.lastTurnaroundEventMs = var6;
      }

      void recordTurnaroundEvent(String var1, long var2) {
         this.lastTurnaroundAction = var1 != null ? var1 : "unknown";
         this.lastTurnaroundEventMs = var2;
      }

      void recordTurnaroundReverseProgress(float var1, float var2) {
         float var3 = var1 - this.reverseStartX;
         float var4 = var2 - this.reverseStartY;
         this.lastTurnaroundReverseDistance = (float)Math.sqrt(var3 * var3 + var4 * var4);
      }

      void recordTurnaroundReverseClear(boolean var1) {
         this.lastTurnaroundReverseClear = var1;
      }

      String turnaroundPhase() {
         return this.turnaroundManeuver.active() ? this.turnaroundManeuver.phaseName() : "none";
      }

      long turnaroundPhaseAgeMs(long var1) {
         return this.turnaroundManeuver.phaseAgeMs(var1);
      }

      float forwardTurnaroundSteering(int var1) {
         this.forwardTurnaroundSteeringBias = var1 < 0 ? -0.85F : 0.85F;
         return this.forwardTurnaroundSteeringBias;
      }

      boolean isTurnaroundReverseRecovery() {
         return this.turnaroundReverseRecovery;
      }

      int turnaroundReverseSide() {
         return this.reverseSteeringBias < 0.0F ? -1 : 1;
      }

      float smoothSteering(float var1, float var2) {
         var1 = NPCVehicleDriver.clamp(var1, -1.0F, 1.0F);
         if (!this.hasLastSteering) {
            this.hasLastSteering = true;
            this.lastSteering = var1;
            return var1;
         } else {
            float var3 = 0.14F + NPCVehicleDriver.clamp(var2 / (float)Math.toRadians(90.0), 0.0F, 1.0F) * 0.22F;
            float var4 = 1.0F / Math.max(0.06F, var3);
            float var5 = NPCVehicleDriver.clamp((var1 - this.lastSteering) * var4, -1.0F, 1.0F);
            this.lastSteering = NPCVehicleDriver.clamp(this.lastSteering + var5 * var3, -1.0F, 1.0F);
            return this.lastSteering;
         }
      }

      void maybeReplan(float var1, float var2, float var3, float var4, float var5, float var6, long var7) {
         if (this.follow == null) {
            if (this.mode == NPCVehicleDriver.DriveMode.NORMAL) {
               if (this.hasLastHeading
                  && NPCVehicleDriver.blockagePassed(
                     this.activeRouteBlockage, var3, var4, (float)Math.cos(this.lastHeadingRad), (float)Math.sin(this.lastHeadingRad)
                  )) {
                  this.activeRouteBlockage = null;
               }

               if (this.route != null && "local-detour".equals(this.route.source) && !this.route.snappedToRoad && !this.route.reachesDestination) {
                  if (this.localDetourObstacle == null && this.distanceSqToFinalWaypoint(var3, var4) <= 256.0F && var7 - this.lastReplanMs >= 1200L) {
                     this.refreshRoute(var3, var4, var5, var7, true);
                  }
               } else if (this.localDetourJoinDistance > 0.0F) {
                  NPCVehicleDriver.RoutePose var11 = this.routePoseAtDistance(this.localDetourJoinDistance, 0);
                  if (var11 != null
                     && this.routeProgress >= this.localDetourJoinDistance - 1.0F
                     && NPCVehicleDriver.distanceSquared(var3, var4, var11.x, var11.y) <= 36.0F) {
                     this.localDetourJoinDistance = 0.0F;
                     this.refreshRoute(var3, var4, var5, var7, true);
                  }
               } else if (this.route != null && !this.route.isEmpty() && this.route.snappedToRoad) {
                  if (!this.bypassState.hasCommittedTrajectory() && !this.turnaroundManeuver.active() && !this.turnaroundReverseRecovery) {
                     if (this.isSemanticRoute() && NPCVehicleDriver.semanticHandoffReached(this.routeProgress, this.route.guidedPrefixLength, var6)) {
                        if (var7 - this.lastReplanMs >= 350L) {
                           this.refreshRoute(var3, var4, var5, var7, true);
                        }
                     } else if (var7 - this.lastReplanMs >= 3500L && this.distanceSqToRoute(var1, var2) > 144.0F) {
                        this.refreshRoute(var3, var4, var5, var7, true);
                     } else if (!this.isExternalRoute()) {
                        if (var7 - this.lastReplanMs >= 3500L) {
                           float var10 = this.isSemanticRoute() ? 10.0F : 28.0F;
                           if (!this.route.reachesDestination && this.distanceSqToFinalWaypoint(var3, var4) <= var10 * var10) {
                              this.refreshRoute(var3, var4, var5, var7, true);
                           }
                        }
                     } else {
                        boolean var9 = this.isTurnCommitted(var7) || this.pathFollower != null && this.pathFollower.junctionTurnCommitted();
                        if (NPCVehicleDriver.externalRouteUpgradeAllowed(var9, this.yawRateRadPerSec)) {
                           if (var7 - this.lastSemanticUpgradeTryMs >= 2000L) {
                              this.lastSemanticUpgradeTryMs = var7;
                              this.upgradeExternalRoute(var3, var4, var5, var7);
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      void proveMetaAhead(Object var1) {
         if (this.route != null && this.route.size() >= 2) {
            this.verifiedMetaDistance = VehicleLocalAccessPlanner.extendVerifiedDistance(
               var1, this.route, this.vehicleGeometry, Math.max(this.routeProgress, this.verifiedMetaDistance)
            );
         }
      }

      private boolean isExternalRoute() {
         return this.route != null
            && this.route.source != null
            && !"npcfw".equals(this.route.source)
            && !"local-detour".equals(this.route.source)
            && !"local-access".equals(this.route.source)
            && !"npcfw-semantic".equals(this.route.source);
      }

      private boolean isSemanticRoute() {
         return this.route != null
            && (
               "npcfw-semantic".equals(this.route.source)
                  || "local-access".equals(this.route.source)
                  || "local-detour".equals(this.route.source) && this.routeProgress >= this.route.guidedPrefixLength
            );
      }

      private boolean upgradeExternalRoute(float var1, float var2, float var3, long var4) {
         VehicleRoadPath.Route var6 = VehicleSemanticRoutePlanner.continueAlongIntent(
            this.globalIntent, var1, var2, var3, this.vehicleGeometry, this.activeRouteBlockage
         );
         return var6 != null
               && var6.size() >= 2
               && var6.snappedToRoad
               && var6.reachesDestination
               && "npcfw-semantic".equals(var6.source)
               && (
                  !this.hasLastHeading
                     || NPCVehicleDriver.blockedRerouteAllowed(
                        var6, this.activeRouteBlockage, var1, var2, (float)Math.cos(this.lastHeadingRad), (float)Math.sin(this.lastHeadingRad)
                     )
               )
            ? this.adoptLoadedRoadRoute(var6, var1, var2, var3, var4)
            : false;
      }

      boolean refreshRoute(float var1, float var2, float var3, long var4, boolean var6) {
         return this.refreshRoute(var1, var2, var3, var4, var6, false);
      }

      private boolean refreshRoute(float var1, float var2, float var3, long var4, boolean var6, boolean var7) {
         if (!var6 && var4 - this.lastReplanMs < 3500L) {
            return false;
         } else {
            this.lastReplanMs = var4;
            VehicleRoadPath.Route var8 = !var7
               ? VehicleSemanticRoutePlanner.continueAlongIntent(this.globalIntent, var1, var2, var3, this.vehicleGeometry, this.activeRouteBlockage)
               : null;
            VehicleSemanticRoutePlanner.Plan var9 = null;
            if (var8 == null || var8.size() < 2 || !var8.snappedToRoad || !var8.reachesDestination) {
               var9 = VehicleSemanticRoutePlanner.planWithIntent(
                  var1, var2, var3, this.requestedX, this.requestedY, this.requestedZ, this.vehicleGeometry, this.activeRouteBlockage
               );
               var8 = var9 != null ? var9.activeRoute : null;
            }

            if (var8 != null && !var8.isEmpty()) {
               if (this.hasLastHeading
                  && !NPCVehicleDriver.blockedRerouteAllowed(
                     var8, this.activeRouteBlockage, var1, var2, (float)Math.cos(this.lastHeadingRad), (float)Math.sin(this.lastHeadingRad)
                  )) {
                  DebugLog.log(String.format(Locale.ROOT, "[NPCFW][Vehicle] rejected backward blocked-route refresh at (%.1f,%.1f)", var1, var2));
                  return false;
               } else if (this.route == null
                  || !"local-detour".equals(this.route.source)
                  || this.route.snappedToRoad
                  || !this.hasLastHeading
                  || !(NPCVehicleDriver.distanceSquared(var1, var2, var8.get(0).x, var8.get(0).y) > 6.25F)
                     && !NPCVehicleDriver.routeStartsBehind(var8, var1, var2, (float)Math.cos(this.lastHeadingRad), (float)Math.sin(this.lastHeadingRad))) {
                  if (!this.adoptLoadedRoadRoute(var8, var1, var2, var3, var4)) {
                     return false;
                  } else {
                     if (var9 != null) {
                        if (var9.globalIntent != null) {
                           this.globalIntent = var9.globalIntent;
                        }

                        this.shadowRoute = var9.shadowRoute;
                     }

                     return true;
                  }
               } else {
                  return false;
               }
            } else {
               return false;
            }
         }
      }

      private boolean adoptLoadedRoadRoute(VehicleRoadPath.Route var1, float var2, float var3, float var4, long var5) {
         BaseVehicle var7 = this.meta.metaVehicle;
         if (var7 != null && var7.addedToWorld) {
            if (var1 != null && var1.size() >= 2) {
               boolean var8 = this.activeRouteBlockage != null || this.route != null && "local-detour".equals(this.route.source) && !this.route.snappedToRoad;
               float var9 = Math.max(10.0F, VehicleObstacleScanner.lookaheadDistance(Math.abs(VehicleAccess.getSpeedKmh(var7)), var1));
               VehicleRoadPath.Waypoint var10 = var1.get(0);
               if (Math.abs(var10.z - var4) > 0.5F) {
                  return false;
               } else if (NPCVehicleDriver.distanceSquared(var2, var3, var10.x, var10.y) <= 6.25F) {
                  return (!var8 || VehicleLocalAccessPlanner.loadedRoadPrefixClear(var7, var1, this.vehicleGeometry, var9)) && this.adoptRoute(var1, var5);
               } else {
                  Vector3f var11 = VehicleAccess.getForwardVector(var7);
                  if (var11 == null) {
                     return false;
                  } else {
                     float var12 = (float)Math.hypot(var11.x, var11.z);
                     if (var12 < 0.001F) {
                        return false;
                     } else {
                        NPCVehicleDriver.RoadConnection var13 = NPCVehicleDriver.connectLoadedRoadRoute(
                           var7, var1, var2, var3, var4, var11.x / var12, var11.z / var12, this.vehicleGeometry
                        );
                        if (var13 != null
                           && (!var8 || VehicleLocalAccessPlanner.loadedRoadPrefixClear(var7, var13.route, this.vehicleGeometry, var9))
                           && this.adoptRoute(var13.route, var5)) {
                           this.localReverseEndDistance = var13.reversePrefixLength;
                           return true;
                        } else {
                           return false;
                        }
                     }
                  }
               }
            } else {
               return false;
            }
         } else {
            return this.adoptRoute(var1, var5);
         }
      }

      private boolean adoptRoute(VehicleRoadPath.Route var1, long var2) {
         this.route = var1;
         this.corridorObstacle = null;
         this.heldStaticStop = null;
         this.retryDetourObstacle = null;
         this.verifiedMetaDistance = 0.0F;
         this.arrivalSearch = null;
         this.arrivalSearchRoute = null;
         this.pendingDirectSearch = null;
         this.localReverseEndDistance = 0.0F;
         this.localReverseBlockedSinceMs = 0L;
         this.localDetourJoinDistance = 0.0F;
         this.clearLocalDetourSearch();
         this.arrivalResolved = NPCVehicleDriver.arrivalRouteResolved(this.route, this.requestedX, this.requestedY, this.requestedZ);
         this.bypassState.clear();
         this.pathFollower = new VehiclePathFollower(var1, this.vehicleGeometry, VehicleRoadGraphShadow.junctionsAlong(var1));
         this.speedController = new VehicleSpeedController(this.pathFollower.drivePath());
         this.recoveryGate.onRouteChanged();
         this.bypassRecoveryGate.onRouteChanged();
         this.waypointIndex = 0;
         this.routeProgress = 0.0F;
         this.hasRouteProgress = false;
         this.lastClosestRoutePoint = null;
         this.mode = NPCVehicleDriver.DriveMode.NORMAL;
         this.lastReplanMs = var2;
         this.recoveryCooldownUntilMs = var2 + 900L;
         this.hasLastSteering = false;
         this.turnCommitUntilMs = 0L;
         this.arrivalWaitStartedMs = 0L;
         return true;
      }

      private float distanceSqToRoute(float var1, float var2) {
         NPCVehicleDriver.ClosestRoutePoint var3 = this.closestRoutePoint(var1, var2);
         if (var3 == null) {
            return Float.MAX_VALUE;
         } else {
            float var4 = var1 - var3.x;
            float var5 = var2 - var3.y;
            return var4 * var4 + var5 * var5;
         }
      }

      private float distanceSqToFinalWaypoint(float var1, float var2) {
         VehicleRoadPath.Waypoint var3 = this.finalWaypoint();
         if (var3 == null) {
            return Float.MAX_VALUE;
         } else {
            float var4 = var1 - var3.x;
            float var5 = var2 - var3.y;
            return var4 * var4 + var5 * var5;
         }
      }

      private VehicleDrivePath.Projection projectDrivePath(float var1, float var2) {
         if (this.pathFollower != null && !this.pathFollower.isEmpty()) {
            VehicleDrivePath.Projection var3 = this.pathFollower.project(var1, var2);
            if (var3 != null) {
               this.routeProgress = this.pathFollower.progress();
               this.hasRouteProgress = this.pathFollower.hasProgress();
            }

            return var3;
         } else {
            return null;
         }
      }

      private NPCVehicleDriver.ClosestRoutePoint closestFromProjection(VehicleDrivePath.Projection var1) {
         if (var1 == null) {
            return null;
         } else {
            int var2 = Math.max(0, Math.min(var1.sourceSegmentIndex, Math.max(0, this.route.size() - 1)));
            int var3 = Math.max(var2, Math.min(var1.sourceSegmentEndIndex, Math.max(0, this.route.size() - 1)));
            return new NPCVehicleDriver.ClosestRoutePoint(var1.x, var1.y, var1.z, var1.tangentX, var1.tangentY, var2, var3, var1.routeDistance);
         }
      }

      private NPCVehicleDriver.ClosestRoutePoint closestRoutePoint(float var1, float var2) {
         return this.closestFromProjection(this.projectDrivePath(var1, var2));
      }

      private NPCVehicleDriver.Direction2 smoothedTangent(int var1) {
         if (this.route != null && this.route.size() >= 2) {
            int var2 = Math.max(0, Math.min(var1, this.route.size() - 2));
            int var3 = Math.max(0, var2 - 2);
            int var4 = Math.min(this.route.size() - 1, var2 + 4);
            NPCVehicleDriver.Direction2 var5 = this.directionBetween(var3, var4);
            if (var5 != null) {
               return var5;
            } else {
               var5 = this.directionBetween(var2, var2 + 1);
               return var5 != null ? var5 : new NPCVehicleDriver.Direction2(1.0F, 0.0F);
            }
         } else {
            return new NPCVehicleDriver.Direction2(1.0F, 0.0F);
         }
      }

      private NPCVehicleDriver.Direction2 segmentTangent(int var1) {
         if (this.route != null && this.route.size() >= 2) {
            int var2 = Math.max(0, Math.min(var1, this.route.size() - 2));
            NPCVehicleDriver.Direction2 var3 = this.directionBetween(var2, var2 + 1);
            return var3 != null ? var3 : new NPCVehicleDriver.Direction2(1.0F, 0.0F);
         } else {
            return new NPCVehicleDriver.Direction2(1.0F, 0.0F);
         }
      }

      private NPCVehicleDriver.Direction2 directionBetween(int var1, int var2) {
         if (this.route != null && var1 >= 0 && var2 > var1 && var2 < this.route.size()) {
            VehicleRoadPath.Waypoint var3 = this.route.get(var1);
            VehicleRoadPath.Waypoint var4 = this.route.get(var2);
            float var5 = var4.x - var3.x;
            float var6 = var4.y - var3.y;
            float var7 = (float)Math.sqrt(var5 * var5 + var6 * var6);
            return var7 < 0.001F ? null : new NPCVehicleDriver.Direction2(var5 / var7, var6 / var7);
         } else {
            return null;
         }
      }
   }

   private static final class FollowDecision {
      static final NPCVehicleDriver.FollowDecision CANCEL = new NPCVehicleDriver.FollowDecision(true, false, false, 0.0F, 0.0F, 0.0F, 0.0F, false);
      static final NPCVehicleDriver.FollowDecision DRIVE = new NPCVehicleDriver.FollowDecision(false, false, false, 0.0F, 0.0F, 0.0F, 0.0F, false);
      final boolean cancel;
      final boolean hardStop;
      final boolean forceCoast;
      final float speedCapKmh;
      final float distance;
      final float desiredGap;
      final float leaderSpeedKmh;
      final boolean staleRoute;

      FollowDecision(boolean var1, boolean var2, boolean var3, float var4, float var5, float var6, float var7, boolean var8) {
         this.cancel = var1;
         this.hardStop = var2;
         this.forceCoast = var3;
         this.speedCapKmh = var4;
         this.distance = var5;
         this.desiredGap = var6;
         this.leaderSpeedKmh = var7;
         this.staleRoute = var8;
      }
   }

   private static final class FollowState {
      final IsoPlayer leader;
      Object followerVehicle;
      Object leaderVehicle;
      float routeTargetX;
      float routeTargetY;
      float routeTargetZ;
      float lastLeaderX;
      float lastLeaderY;
      float leaderDirectionX;
      float leaderDirectionY;
      boolean hasLeaderDirection;
      long lastRetargetAttemptMs;

      FollowState(IsoPlayer var1, Object var2, Object var3, float var4, float var5, float var6, float var7, float var8, long var9) {
         this.leader = var1;
         this.followerVehicle = var2;
         this.leaderVehicle = var3;
         this.routeTargetX = var4;
         this.routeTargetY = var5;
         this.routeTargetZ = var6;
         this.lastLeaderX = var7;
         this.lastLeaderY = var8;
         Vector3f var11 = VehicleAccess.getForwardVector(var3);
         if (var11 != null) {
            float var12 = (float)Math.sqrt(var11.x * var11.x + var11.z * var11.z);
            if (var12 > 0.001F) {
               this.leaderDirectionX = var11.x / var12;
               this.leaderDirectionY = var11.z / var12;
               this.hasLeaderDirection = true;
            }
         }

         this.lastRetargetAttemptMs = var9;
      }

      void observeLeaderMotion(float var1, float var2) {
         float var3 = var1 - this.lastLeaderX;
         float var4 = var2 - this.lastLeaderY;
         float var5 = var3 * var3 + var4 * var4;
         if (!(var5 < 9.0F)) {
            float var6 = (float)Math.sqrt(var5);
            this.leaderDirectionX = var3 / var6;
            this.leaderDirectionY = var4 / var6;
            this.hasLeaderDirection = true;
            this.lastLeaderX = var1;
            this.lastLeaderY = var2;
         }
      }
   }

   private static final class MetaDriveState {
      final ArrayList<NPCVehicleDriver.MetaOccupant> metaOccupants = new ArrayList<>();
      BaseVehicle metaVehicle;
      boolean metaActive;
      boolean metaCancelRequested;
      boolean metaVehicleWasRunning;
      boolean metaDestinationReached;
      int metaSirenMode;
      int metaRouteSegment;
      float metaX;
      float metaY;
      float metaZ;
      float metaStartX;
      float metaStartY;
      float metaHeading;
      float metaRouteDistance;
      float metaVerifiedLimitDistance;
      long metaLastTickMs;
      long metaLastMaterializeAttemptMs;

      boolean rememberVehicleOccupants(BaseVehicle var1, IsoPlayer var2) {
         if (var1 != null && var2 != null && var1.hasPassenger()) {
            ArrayList var3 = new ArrayList();
            boolean var4 = false;

            for (int var5 = 0; var5 < var1.getMaxPassengers(); var5++) {
               IsoGameCharacter var6 = var1.getCharacter(var5);
               if (var6 != null) {
                  if (!(var6 instanceof IsoNPC)) {
                     this.metaOccupants.clear();
                     this.metaVehicle = null;
                     return false;
                  }

                  var3.add(new NPCVehicleDriver.MetaOccupant(var6, var5));
                  if (var6 == var2 && var5 == 0) {
                     var4 = true;
                  }
               }
            }

            if (!var4) {
               this.metaOccupants.clear();
               this.metaVehicle = null;
               return false;
            } else {
               this.metaOccupants.clear();
               this.metaOccupants.addAll(var3);
               this.metaVehicle = var1;
               return true;
            }
         } else {
            this.metaOccupants.clear();
            this.metaVehicle = null;
            return false;
         }
      }

      boolean canSuspendRememberedOccupants() {
         if (this.metaVehicle != null && !this.metaOccupants.isEmpty()) {
            for (NPCVehicleDriver.MetaOccupant var2 : this.metaOccupants) {
               if (!(var2.character instanceof IsoNPC) || ((IsoPlayer)var2.character).isLocalPlayer()) {
                  return false;
               }
            }

            return true;
         } else {
            return false;
         }
      }

      boolean captureMetaOccupants(BaseVehicle var1, IsoPlayer var2) {
         if (var1 != null && this.metaVehicle == var1 && this.metaSeat(var2) == 0 && this.canSuspendRememberedOccupants()) {
            this.metaCancelRequested = false;
            return true;
         } else {
            return false;
         }
      }

      int metaSeat(IsoPlayer var1) {
         for (NPCVehicleDriver.MetaOccupant var3 : this.metaOccupants) {
            if (var3.character == var1) {
               return var3.seat;
            }
         }

         return -1;
      }

      void restoreVehicleActivity(BaseVehicle var1) {
         if (var1 != null) {
            if (this.metaVehicleWasRunning && !var1.isEngineRunning()) {
               var1.resumeRunningAfterLoad();
            }

            if (this.metaSirenMode != 0) {
               var1.setLightbarSirenMode(this.metaSirenMode);
            }
         }
      }
   }

   private static final class MetaOccupant {
      final IsoGameCharacter character;
      final int seat;

      MetaOccupant(IsoGameCharacter var1, int var2) {
         this.character = var1;
         this.seat = var2;
      }
   }

   private static final class RoadConnection {
      final VehicleRoadPath.Route route;
      final float reversePrefixLength;

      RoadConnection(VehicleRoadPath.Route var1, float var2) {
         this.route = var1;
         this.reversePrefixLength = var2;
      }
   }

   private static final class RoutePose {
      final float x;
      final float y;
      final float z;
      final float tangentX;
      final float tangentY;
      final int segmentIndex;
      final float routeDistance;

      RoutePose(float var1, float var2, float var3, float var4, float var5, int var6, float var7) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.tangentX = var4;
         this.tangentY = var5;
         this.segmentIndex = var6;
         this.routeDistance = var7;
      }
   }

   private static enum SpeedMode {
      MEDIUM("medium", 0.62F, 62.0F, 0.86F),
      MAX("max", 0.95F, 105.0F, 1.0F);

      final String luaName;
      final float cruiseFactor;
      final float cruiseCap;
      final float turnSpeedScale;

      private SpeedMode(String nullxx, float nullxxx, float nullxxxx, float nullxxxxx) {
         this.luaName = nullxx;
         this.cruiseFactor = nullxxx;
         this.cruiseCap = nullxxxx;
         this.turnSpeedScale = nullxxxxx;
      }

      static NPCVehicleDriver.SpeedMode fromName(String var0) {
         return var0 != null && "medium".equalsIgnoreCase(var0) ? MEDIUM : MAX;
      }
   }

   private static final class SteeringTarget {
      final float x;
      final float y;
      final float z;

      SteeringTarget(float var1, float var2, float var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }
   }

   static final class Telemetry {
      final String mode;
      final VehicleRoadPath.Route route;
      final String routeSource;
      final float routeProgress;
      final float routeRemaining;
      final float targetSpeed;
      final float rawTargetSpeed;
      final float bendLookahead;
      final float bendCurvature;
      final String junctionPhase;
      final float junctionAngle;
      final int junctionCount;
      final float curveLimit;
      final float arrivalLimit;
      final float externalCap;
      final String control;
      final boolean wrongWay;
      final boolean hardStop;
      final boolean forceCoast;
      final String recoveryState;
      final float appliedSteering;
      final boolean appliedForward;
      final boolean appliedBackward;
      final boolean appliedBrake;
      final long appliedControlMs;
      final boolean hasControlTarget;
      final float controlTargetX;
      final float controlTargetY;
      final float controlTargetZ;
      final boolean avoidingObstacle;
      final boolean localPlanAvoiding;
      final boolean localPlanBlockedAhead;
      final float localPlanSpeedCap;
      final VehicleObstacleScanner.Result obstacle;
      final int obstacleSnapshotId;
      final boolean bypassActive;
      final String bypassKind;
      final String bypassPhase;
      final int bypassSide;
      final float bypassOffRoadRatio;
      final float bypassProgress;
      final float bypassLength;
      final float bypassSpeedCap;
      final float bypassCurvature;
      final float bypassBlockerX;
      final float bypassBlockerY;
      final float bypassBlockerRadius;
      final int bypassTrajectoryId;
      final VehicleBypassTrajectory bypassTrajectory;
      final boolean turnaroundCandidate;
      final String turnaroundEligibility;
      final int turnaroundAttemptId;
      final String turnaroundPhase;
      final long turnaroundPhaseAgeMs;
      final int turnaroundPreferredSide;
      final float turnaroundForwardLeftClearance;
      final float turnaroundForwardRightClearance;
      final float turnaroundReverseLeftClearance;
      final float turnaroundReverseRightClearance;
      final String turnaroundForwardLeftBlocker;
      final String turnaroundForwardRightBlocker;
      final String turnaroundReverseLeftBlocker;
      final String turnaroundReverseRightBlocker;
      final float turnaroundMinimumForwardClearance;
      final float turnaroundMinimumReverseClearance;
      final int turnaroundForwardSide;
      final int turnaroundReverseSide;
      final String turnaroundDecisionReason;
      final String turnaroundAction;
      final long turnaroundDecisionAgeMs;
      final boolean turnaroundReverseClear;
      final float turnaroundReverseDistance;
      final float turnaroundReverseRequiredDistance;
      final int turnaroundCommittedForwardSide;
      final int turnaroundCommittedReverseSide;
      final float turnaroundForwardYaw;
      final float turnaroundReverseYaw;
      final float turnaroundManeuverSpeedCap;

      Telemetry(NPCVehicleDriver.DriveOrder var1) {
         VehicleSpeedController.Decision var2 = var1.lastSpeedDecision;
         VehicleBypassTrajectory var3 = var1.bypassState.trajectory();
         VehicleTurnaroundPlanner.Decision var4 = var1.lastTurnaroundDecision != null
            ? var1.lastTurnaroundDecision
            : VehicleTurnaroundPlanner.Decision.blocked();
         long var5 = System.currentTimeMillis();
         this.mode = var1.mode.name().toLowerCase(Locale.ROOT);
         this.route = var1.route;
         this.routeSource = var1.route != null ? var1.route.source : "none";
         this.routeProgress = var1.routeProgress;
         this.routeRemaining = var1.route != null ? Math.max(0.0F, var1.route.totalLength - var1.routeProgress) : 0.0F;
         this.targetSpeed = var2 != null ? var2.targetSpeedKmh : 0.0F;
         this.rawTargetSpeed = var2 != null ? var2.rawTargetSpeedKmh : 0.0F;
         this.bendLookahead = var1.pathFollower != null ? var1.pathFollower.activeLookaheadDistance() : 0.0F;
         this.bendCurvature = var1.pathFollower != null ? var1.pathFollower.activeSignedCurvature() : 0.0F;
         this.junctionPhase = var1.pathFollower != null ? var1.pathFollower.junctionPhase() : "none";
         this.junctionAngle = var1.pathFollower != null ? var1.pathFollower.junctionAngle() : 0.0F;
         this.junctionCount = var1.pathFollower != null ? var1.pathFollower.junctionCount() : 0;
         this.curveLimit = var2 != null ? var2.curveLimitKmh : 0.0F;
         this.arrivalLimit = var2 != null ? var2.arrivalLimitKmh : 0.0F;
         this.externalCap = var1.lastExternalSpeedCap;
         this.control = var2 != null ? var2.control.name().toLowerCase(Locale.ROOT) : "none";
         this.wrongWay = var1.lastWrongWay;
         this.hardStop = var1.lastHardStop;
         this.forceCoast = var1.lastForceCoast;
         this.recoveryState = var1.recoveryState();
         this.appliedSteering = var1.lastAppliedControlSteering;
         this.appliedForward = var1.lastAppliedControlForward;
         this.appliedBackward = var1.lastAppliedControlBackward;
         this.appliedBrake = var1.lastAppliedControlBrake;
         this.appliedControlMs = var1.lastAppliedControlMs;
         this.hasControlTarget = var1.hasLastControlTarget;
         this.controlTargetX = var1.lastControlTargetX;
         this.controlTargetY = var1.lastControlTargetY;
         this.controlTargetZ = var1.lastControlTargetZ;
         this.avoidingObstacle = var1.lastAvoidingObstacle;
         this.localPlanAvoiding = var1.lastLocalPlanAvoiding;
         this.localPlanBlockedAhead = var1.lastLocalPlanBlockedAhead;
         this.localPlanSpeedCap = var1.lastLocalPlanSpeedCap;
         this.obstacle = var1.lastObstacleResult;
         this.obstacleSnapshotId = var1.obstacleSnapshotId;
         this.bypassActive = var1.bypassState.active();
         this.bypassKind = this.bypassActive ? var1.bypassState.kind().name().toLowerCase(Locale.ROOT) : "none";
         this.bypassPhase = this.bypassActive ? var1.bypassState.phase().name().toLowerCase(Locale.ROOT) : "none";
         this.bypassSide = this.bypassActive ? var1.bypassState.side() : 0;
         this.bypassOffRoadRatio = this.bypassActive ? var1.bypassState.offRoadRatio() : Float.NaN;
         this.bypassProgress = this.bypassActive ? var1.bypassState.trajectoryProgress() : 0.0F;
         this.bypassLength = var3 != null ? var3.totalLength() : 0.0F;
         this.bypassSpeedCap = this.bypassActive ? var1.bypassState.speedCap(var1.routeProgress) : 0.0F;
         this.bypassCurvature = var3 != null ? var3.curvatureAt(this.bypassProgress) : 0.0F;
         this.bypassBlockerX = this.bypassActive ? var1.bypassState.blockerX() : 0.0F;
         this.bypassBlockerY = this.bypassActive ? var1.bypassState.blockerY() : 0.0F;
         this.bypassBlockerRadius = this.bypassActive ? var1.bypassState.blockerRadius() : 0.0F;
         this.bypassTrajectoryId = var1.activeBypassTrajectoryId;
         this.bypassTrajectory = var3;
         this.turnaroundCandidate = var1.lastTurnaroundCandidate;
         this.turnaroundEligibility = var1.lastTurnaroundEligibility;
         this.turnaroundAttemptId = var1.activeTurnaroundAttemptId;
         this.turnaroundPhase = var1.turnaroundPhase();
         this.turnaroundPhaseAgeMs = var1.turnaroundPhaseAgeMs(var5);
         this.turnaroundPreferredSide = var1.lastTurnaroundPreferredSide;
         this.turnaroundForwardLeftClearance = var4.forwardLeftClearance;
         this.turnaroundForwardRightClearance = var4.forwardRightClearance;
         this.turnaroundReverseLeftClearance = var4.reverseLeftClearance;
         this.turnaroundReverseRightClearance = var4.reverseRightClearance;
         this.turnaroundForwardLeftBlocker = var4.forwardLeftBlocker;
         this.turnaroundForwardRightBlocker = var4.forwardRightBlocker;
         this.turnaroundReverseLeftBlocker = var4.reverseLeftBlocker;
         this.turnaroundReverseRightBlocker = var4.reverseRightBlocker;
         this.turnaroundMinimumForwardClearance = var4.minimumForwardClearance;
         this.turnaroundMinimumReverseClearance = var4.minimumReverseClearance;
         this.turnaroundForwardSide = var4.forwardSide;
         this.turnaroundReverseSide = var4.reverseSide;
         this.turnaroundDecisionReason = var4.reason;
         this.turnaroundAction = var1.lastTurnaroundAction;
         this.turnaroundDecisionAgeMs = var1.lastTurnaroundDecisionMs > 0L ? Math.max(0L, var5 - var1.lastTurnaroundDecisionMs) : 0L;
         this.turnaroundReverseClear = var1.lastTurnaroundReverseClear;
         this.turnaroundReverseDistance = var1.lastTurnaroundReverseDistance;
         this.turnaroundReverseRequiredDistance = var1.lastTurnaroundReverseRequiredDistance;
         this.turnaroundCommittedForwardSide = var1.turnaroundForwardSide();
         this.turnaroundCommittedReverseSide = var1.turnaroundCommittedReverseSide();
         this.turnaroundForwardYaw = var1.turnaroundForwardYaw();
         this.turnaroundReverseYaw = var1.turnaroundReverseYaw();
         this.turnaroundManeuverSpeedCap = var1.turnaroundSpeedCap();
      }
   }
}
