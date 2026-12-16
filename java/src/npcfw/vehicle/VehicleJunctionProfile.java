package npcfw.vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

final class VehicleJunctionProfile {
   private static final float TURN_THRESHOLD_RAD = (float)Math.toRadians(25.0);
   private final List<VehicleJunctionProfile.Maneuver> maneuvers;

   private VehicleJunctionProfile(List<VehicleJunctionProfile.Maneuver> var1) {
      this.maneuvers = Collections.unmodifiableList(new ArrayList<>(var1));
   }

   static VehicleJunctionProfile build(VehicleDrivePath var0, VehicleRoadPath.Route var1, List<PackedRoadGraph.JunctionMatch> var2) {
      if (var0 != null && var1 != null && var1.size() >= 2) {
         ArrayList<VehicleJunctionProfile.Seed> var3 = new ArrayList();

         for (VehicleRoadPath.TurnEvent var5 : var1.turnEvents) {
            if (var5 != null && "junction".equalsIgnoreCase(var5.kind)) {
               var3.add(new VehicleJunctionProfile.Seed(var5.distance, var5.x, var5.y, Math.max(2.0F, var5.width), var5.angleRad, 0, 0, true));
            }
         }

         if (var2 != null) {
            for (PackedRoadGraph.JunctionMatch var14 : var2) {
               if (var14 != null) {
                  VehicleJunctionProfile.Seed var6 = nearbySeed(var3, var14.routeDistance, 7.0F);
                  if (var6 != null) {
                     var6.width = Math.max(var6.width, var14.width);
                     var6.arms = Math.max(var6.arms, var14.arms);
                     var6.roadClass = Math.max(var6.roadClass, var14.roadClass);
                  } else {
                     var3.add(new VehicleJunctionProfile.Seed(var14.routeDistance, var14.x, var14.y, var14.width, 0.0F, var14.roadClass, var14.arms, false));
                  }
               }
            }
         }

         var3.sort(Comparator.comparingDouble(var0x -> var0x.distance));
         ArrayList var13 = new ArrayList();

         for (VehicleJunctionProfile.Seed var16 : var3) {
            float var7 = clamp(var16.distance, 0.0F, var0.totalLength());
            float var8 = signedTurnAngle(var0, var7, var16.width);
            if (Math.abs(var16.angle) > Math.abs(var8) + 0.05F) {
               float var9 = Math.signum(var8);
               if (var9 == 0.0F) {
                  var9 = Math.signum(var0.signedCurvatureAt(var7));
               }

               if (var9 == 0.0F) {
                  var9 = 1.0F;
               }

               var8 = var9 * Math.abs(var16.angle);
            }

            float var17 = Math.abs(var8);
            float var10 = clamp(5.0F + var16.width * 0.45F + var17 * 2.8F, 6.0F, 15.0F);
            float var11 = clamp(4.0F + var16.width * 0.35F + var17 * 1.8F, 5.0F, 12.0F);
            var13.add(new VehicleJunctionProfile.Maneuver(var7, var16.x, var16.y, var16.width, var8, var10, var11, var16.roadClass, var16.arms, var16.semantic));
         }

         return new VehicleJunctionProfile(mergeNearby(var13));
      } else {
         return new VehicleJunctionProfile(Collections.emptyList());
      }
   }

   int size() {
      return this.maneuvers.size();
   }

   float limitLookahead(float var1, float var2, float var3) {
      VehicleJunctionProfile.Maneuver var4 = this.maneuverNear(var1, 28.0F, 5.0F, true);
      if (var4 == null) {
         return var3;
      } else {
         float var5 = var4.distance - var1;
         if (var5 > 1.0F) {
            float var7 = var5 + clamp(3.8F + var2 * 0.018F, 4.0F, 5.6F);
            return clamp(Math.min(var3, var7), 5.5F, var3);
         } else if (var5 >= -var4.exitDistance) {
            float var6 = clamp(5.4F + var2 * 0.035F, 5.5F, 8.5F);
            return clamp(Math.min(var3, var6), 5.5F, var3);
         } else {
            return var3;
         }
      }
   }

   float projectionCeiling(float var1, float var2, float var3) {
      VehicleJunctionProfile.Maneuver var4 = this.maneuverNear(var1, 24.0F, 3.0F, true);
      if (var4 == null) {
         return var3;
      } else {
         float var5 = var4.distance - var1;
         if (var5 > 1.0F) {
            return Math.min(var3, var4.distance + 0.8F);
         } else {
            float var6 = var1 + Math.max(2.4F, var2 * 3.0F + 1.0F);
            return Math.min(var3, Math.min(var6, var4.distance + var4.exitDistance));
         }
      }
   }

   boolean turnCommitted(float var1) {
      VehicleJunctionProfile.Maneuver var2 = this.maneuverNear(var1, 24.0F, 0.0F, true);
      if (var2 != null && var1 >= var2.distance - var2.approachDistance) {
         return true;
      } else {
         var2 = this.maneuverNear(var1, 0.0F, 12.0F, true);
         return var2 != null && var1 <= var2.distance + var2.exitDistance;
      }
   }

   float speedCap(float var1, float var2, float var3) {
      VehicleJunctionProfile.Maneuver var4 = this.maneuverNear(var1, 42.0F, 12.0F, true);
      if (var4 != null && !(var2 <= 0.0F)) {
         float var5 = (float)Math.toDegrees(Math.abs(var4.signedAngle));
         float var6 = clamp((var5 - 25.0F) / 75.0F, 0.0F, 1.0F);
         float var7 = clamp((var4.width - 6.0F) * 1.25F, -4.0F, 8.0F);
         float var8 = var2 - var6 * Math.max(0.0F, var2 - 38.0F) + var7;
         if (var5 > 112.0F) {
            var8 = Math.min(var8, 32.0F + var7);
         }

         var8 = clamp(var8 * clamp(var3, 0.65F, 1.15F), 24.0F, var2);
         float var9 = var4.distance - var1;
         if (var9 > 1.0F) {
            float var10 = Math.max(0.0F, var9 - 1.0F);
            float var11 = var8 / 3.6F;
            float var12 = (float)Math.sqrt(var11 * var11 + 6.3F * var10);
            return Math.min(var2, Math.max(var8, var12 * 3.6F));
         } else {
            return var9 >= -var4.exitDistance ? var8 : 0.0F;
         }
      } else {
         return 0.0F;
      }
   }

   String phase(float var1) {
      VehicleJunctionProfile.Maneuver var2 = this.maneuverNear(var1, 35.0F, 14.0F, false);
      if (var2 == null) {
         return "none";
      } else {
         float var3 = var2.distance - var1;
         if (var3 > 1.5F) {
            return Math.abs(var2.signedAngle) >= TURN_THRESHOLD_RAD ? "turn-approach" : "straight-approach";
         } else if (var3 >= -1.5F) {
            return Math.abs(var2.signedAngle) >= TURN_THRESHOLD_RAD ? "turn-inside" : "straight-inside";
         } else if (-var3 <= var2.exitDistance) {
            return Math.abs(var2.signedAngle) >= TURN_THRESHOLD_RAD ? "turn-exit" : "straight-exit";
         } else {
            return "none";
         }
      }
   }

   float activeAngle(float var1) {
      VehicleJunctionProfile.Maneuver var2 = this.maneuverNear(var1, 35.0F, 14.0F, false);
      return var2 != null ? var2.signedAngle : 0.0F;
   }

   private VehicleJunctionProfile.Maneuver maneuverNear(float var1, float var2, float var3, boolean var4) {
      VehicleJunctionProfile.Maneuver var5 = null;
      float var6 = Float.MAX_VALUE;

      for (VehicleJunctionProfile.Maneuver var8 : this.maneuvers) {
         if (!var4 || !(Math.abs(var8.signedAngle) < TURN_THRESHOLD_RAD)) {
            float var9 = var8.distance - var1;
            if (!(var9 < -var3)) {
               if (var9 > var2) {
                  break;
               }

               float var10 = Math.abs(var9);
               if (var10 < var6) {
                  var5 = var8;
                  var6 = var10;
               }
            }
         }
      }

      return var5;
   }

   private static float signedTurnAngle(VehicleDrivePath var0, float var1, float var2) {
      float var3 = clamp(5.0F + var2 * 0.45F, 6.0F, 12.0F);
      float var4 = clamp(var3 * 0.25F, 1.5F, 2.8F);
      VehicleDrivePath.Sample var5 = var0.sample(var1 - var3, 0);
      VehicleDrivePath.Sample var6 = var0.sample(var1 - var4, var5 != null ? var5.segmentIndex : 0);
      VehicleDrivePath.Sample var7 = var0.sample(var1 + var4, var6 != null ? var6.segmentIndex : 0);
      VehicleDrivePath.Sample var8 = var0.sample(var1 + var3, var7 != null ? var7.segmentIndex : 0);
      if (var5 != null && var6 != null && var7 != null && var8 != null) {
         float var9 = var6.x - var5.x;
         float var10 = var6.y - var5.y;
         float var11 = var8.x - var7.x;
         float var12 = var8.y - var7.y;
         float var13 = length(var9, var10);
         float var14 = length(var11, var12);
         if (!(var13 < 0.5F) && !(var14 < 0.5F)) {
            var9 /= var13;
            var10 /= var13;
            var11 /= var14;
            var12 /= var14;
            float var15 = var9 * var12 - var10 * var11;
            float var16 = clamp(var9 * var11 + var10 * var12, -1.0F, 1.0F);
            return (float)Math.atan2(var15, var16);
         } else {
            return 0.0F;
         }
      } else {
         return 0.0F;
      }
   }

   private static VehicleJunctionProfile.Seed nearbySeed(List<VehicleJunctionProfile.Seed> var0, float var1, float var2) {
      VehicleJunctionProfile.Seed var3 = null;
      float var4 = var2;

      for (VehicleJunctionProfile.Seed var6 : var0) {
         float var7 = Math.abs(var6.distance - var1);
         if (var7 <= var4) {
            var3 = var6;
            var4 = var7;
         }
      }

      return var3;
   }

   private static List<VehicleJunctionProfile.Maneuver> mergeNearby(List<VehicleJunctionProfile.Maneuver> var0) {
      if (var0.size() < 2) {
         return var0;
      } else {
         ArrayList var1 = new ArrayList();

         for (VehicleJunctionProfile.Maneuver var3 : var0) {
            if (var1.isEmpty()) {
               var1.add(var3);
            } else {
               VehicleJunctionProfile.Maneuver var4 = (VehicleJunctionProfile.Maneuver)var1.get(var1.size() - 1);
               if (var3.distance - var4.distance > 6.5F) {
                  var1.add(var3);
               } else if (var3.semantic && !var4.semantic || Math.abs(var3.signedAngle) > Math.abs(var4.signedAngle)) {
                  var1.set(var1.size() - 1, var3);
               }
            }
         }

         return var1;
      }
   }

   private static float length(float var0, float var1) {
      return (float)Math.sqrt(var0 * var0 + var1 * var1);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   static final class Maneuver {
      final float distance;
      final float x;
      final float y;
      final float width;
      final float signedAngle;
      final float approachDistance;
      final float exitDistance;
      final int roadClass;
      final int arms;
      final boolean semantic;

      Maneuver(float var1, float var2, float var3, float var4, float var5, float var6, float var7, int var8, int var9, boolean var10) {
         this.distance = var1;
         this.x = var2;
         this.y = var3;
         this.width = var4;
         this.signedAngle = var5;
         this.approachDistance = var6;
         this.exitDistance = var7;
         this.roadClass = var8;
         this.arms = var9;
         this.semantic = var10;
      }
   }

   private static final class Seed {
      final float distance;
      final float x;
      final float y;
      float width;
      final float angle;
      int roadClass;
      int arms;
      final boolean semantic;

      Seed(float var1, float var2, float var3, float var4, float var5, int var6, int var7, boolean var8) {
         this.distance = var1;
         this.x = var2;
         this.y = var3;
         this.width = var4;
         this.angle = var5;
         this.roadClass = var6;
         this.arms = var7;
         this.semantic = var8;
      }
   }
}
