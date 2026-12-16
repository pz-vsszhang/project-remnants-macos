package npcfw.ai.combat;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.WeakHashMap;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.physics.BallisticsController;
import zombie.core.physics.PhysicsShapeAssetManager;
import zombie.core.physics.Transform;
import zombie.core.physics.WorldSimulation;
import zombie.core.physics.PhysicsShape.OneMesh;
import zombie.iso.IsoCell;
import zombie.iso.IsoChunk;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.LosUtil;
import zombie.iso.Vector3;
import zombie.iso.LosUtil.TestResults;
import zombie.iso.SpriteDetails.IsoFlagType;
import zombie.iso.objects.IsoDoor;
import zombie.iso.objects.IsoThumpable;
import zombie.iso.objects.IsoWindow;
import zombie.scripting.ScriptManager;
import zombie.scripting.objects.PhysicsShapeScript;
import zombie.scripting.objects.VehicleScript;
import zombie.scripting.objects.VehicleScript.PhysicsShape;
import zombie.vehicles.BaseVehicle;

public final class RangedCoverGeometry {
   private static final float EPS = 5.0E-4F;
   public static final float PHYSICS_HEIGHT = 2.44949F;
   private static final int MAX_RAY_TILES = 128;
   private static final LinkedHashMap<String, RangedCoverGeometry.MeshCache> MESHES = new LinkedHashMap<>(32, 0.75F, true);
   private static final WeakHashMap<BaseVehicle, RangedCoverGeometry.VehicleCache> VEHICLES = new WeakHashMap<>();

   private RangedCoverGeometry() {
   }

   public static float bodyHeight(IsoMovingObject var0) {
      if (var0 instanceof IsoGameCharacter) {
         IsoGameCharacter var1 = (IsoGameCharacter)var0;
         if (var1.isOnFloor()) {
            return 0.2F;
         } else {
            float var2 = var1.getChestHeight();
            if (Float.isFinite(var2) && var2 > 0.0F) {
               return var1.isSneaking() ? Math.min(var2, 0.34F) : var2;
            } else {
               return var1.isSneaking() ? 0.4F : 0.65F;
            }
         }
      } else {
         return 0.6F;
      }
   }

   public static boolean canSee(IsoPlayer var0, IsoMovingObject var1) {
      return exposedPoint(var0, var1, false, null);
   }

   public static float observedHeight(IsoPlayer var0, IsoMovingObject var1) {
      Vector3 var2 = new Vector3();
      return exposedPoint(var0, var1, false, var2) ? var2.z - var1.getZ() : Float.NaN;
   }

   public static float aimHeight(IsoPlayer var0, IsoMovingObject var1) {
      Vector3 var2 = new Vector3();
      return aimPoint(var0, var1, var2) ? var2.z - var1.getZ() : bodyHeight(var1);
   }

   public static boolean aimPoint(IsoPlayer var0, IsoMovingObject var1, Vector3 var2) {
      return exposedPoint(var0, var1, true, var2);
   }

   private static boolean exposedPoint(IsoPlayer var0, IsoMovingObject var1, boolean var2, Vector3 var3) {
      if (var0 != null && var1 != null && var0.getCell() != null) {
         float var4 = var1.getX() - var0.getX();
         float var5 = var1.getY() - var0.getY();
         float var6 = (float)Math.hypot(var4, var5);
         float var7 = var6 > 0.01F ? -var5 / var6 : 1.0F;
         float var8 = var6 > 0.01F ? var4 / var6 : 0.0F;
         float var9 = bodyHeight(var1);
         float var10 = headHeight(var1);
         float var11 = var0.getZ() + headHeight(var0);
         Vector3 var12 = var2 ? muzzle(var0) : null;

         for (int var13 = 0; var13 < 6; var13++) {
            boolean var14 = (var13 & 1) != 0;
            if (!var14 || !(var10 <= var9)) {
               float var15 = var13 < 2 ? 0.0F : (var13 < 4 ? -1.0F : 1.0F) * (var14 ? 0.09F : 0.18F);
               float var16 = var1.getX() + var7 * var15;
               float var17 = var1.getY() + var8 * var15;
               float var18 = var1.getZ() + (var14 ? var10 : var9);
               if (clear(var0.getCell(), var0.getX(), var0.getY(), var11, var16, var17, var18, true, var0.getVehicle())
                  && (!var2 || clear(var0.getCell(), var12.x, var12.y, var12.z, var16, var17, var18, false, var0.getVehicle()))) {
                  if (var3 != null) {
                     var3.set(var16, var17, var18);
                  }

                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static float headHeight(IsoMovingObject var0) {
      float var1 = bodyHeight(var0);
      if (var0 instanceof IsoGameCharacter && ((IsoGameCharacter)var0).isOnFloor()) {
         return var1;
      } else {
         boolean var2 = var0 instanceof IsoGameCharacter && ((IsoGameCharacter)var0).isSneaking();
         return Math.min(0.82F, var1 + (var2 ? 0.12F : 0.18F));
      }
   }

   public static boolean clearShot(IsoPlayer var0, IsoMovingObject var1) {
      return aimPoint(var0, var1, null);
   }

   public static Vector3 muzzle(IsoPlayer var0) {
      BallisticsController var1 = var0.getBallisticsController();
      Vector3 var2 = var1 != null ? var1.getMuzzlePosition() : null;
      return var0.primaryHandModel != null
            && var2 != null
            && finite(var2.x, var2.y, var2.z)
            && CombatTactics.distanceSq(var0.getX(), var0.getY(), var2.x, var2.y) < 4.0F
            && var2.z >= var0.getZ() + 0.1F
            && var2.z <= var0.getZ() + 0.9F
         ? new Vector3(var2.x, var2.y, var2.z)
         : new Vector3(var0.getX(), var0.getY(), var0.getZ() + bodyHeight(var0));
   }

   public static boolean clear(IsoCell var0, float var1, float var2, float var3, float var4, float var5, float var6, boolean var7, BaseVehicle var8) {
      RangedCoverGeometry.Hit var9 = trace(var0, var1, var2, var3, var4, var5, var6, var7, var8);
      if (!var9.blocked && !var9.unknown) {
         if (floor(var3) != floor(var6)) {
            return true;
         } else {
            try {
               TestResults var10 = LosUtil.lineClear(var0, floor(var1), floor(var2), floor(var3), floor(var4), floor(var5), floor(var6), false);
               if (var10 == TestResults.ClearThroughClosedDoor) {
                  return false;
               } else if (var10 != TestResults.Blocked) {
                  return true;
               } else if (!var9.partial && (var7 || !var9.nonBlocking)) {
                  RangedCoverGeometry.Hit var11 = trace(
                     var0, floor(var1) + 0.5F, floor(var2) + 0.5F, var3, floor(var4) + 0.5F, floor(var5) + 0.5F, var6, var7, var8
                  );
                  return var11.blocked && !var11.unknown;
               } else {
                  return true;
               }
            } catch (RuntimeException var12) {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static RangedCoverGeometry.Hit trace(
      IsoCell var0, float var1, float var2, float var3, float var4, float var5, float var6, boolean var7, BaseVehicle var8
   ) {
      RangedCoverGeometry.Hit var9 = new RangedCoverGeometry.Hit();
      if (var0 != null && finite(var1, var2, var3, var4, var5, var6)) {
         int var10 = floor(var1);
         int var11 = floor(var2);
         int var12 = floor(var3);
         int var13 = floor(var4);
         int var14 = floor(var5);
         int var15 = floor(var6);
         if (Math.abs(var13 - var10) + Math.abs(var14 - var11) + Math.abs(var15 - var12) > 128) {
            var9.unknown = true;
            return var9;
         } else {
            float var16 = var4 - var1;
            float var17 = var5 - var2;
            float var18 = var6 - var3;
            int var19 = var16 > 0.0F ? 1 : -1;
            int var20 = var17 > 0.0F ? 1 : -1;
            int var21 = var18 > 0.0F ? 1 : -1;
            float var22 = boundary(var1, var16, var10, var19);
            float var23 = boundary(var2, var17, var11, var20);
            float var24 = boundary(var3, var18, var12, var21);

            for (int var25 = 0; var25 <= 128; var25++) {
               square(var0, var10, var11, var12, var1, var2, var3, var4, var5, var6, var7, var9);
               if (var10 == var13 && var11 == var14 && var12 == var15) {
                  break;
               }

               float var26 = Math.min(var22, Math.min(var23, var24));
               if (var26 > 1.0F || !Float.isFinite(var26)) {
                  break;
               }

               boolean var27 = var22 <= var26 + 5.0E-4F;
               boolean var28 = var23 <= var26 + 5.0E-4F;
               boolean var29 = var24 <= var26 + 5.0E-4F;
               if (var27 && var28) {
                  square(var0, var10 + var19, var11, var12, var1, var2, var3, var4, var5, var6, var7, var9);
                  square(var0, var10, var11 + var20, var12, var1, var2, var3, var4, var5, var6, var7, var9);
               }

               if (var27) {
                  var10 += var19;
                  var22 += Math.abs(1.0F / var16);
               }

               if (var28) {
                  var11 += var20;
                  var23 += Math.abs(1.0F / var17);
               }

               if (var29) {
                  var12 += var21;
                  var24 += Math.abs(1.0F / var18);
               }
            }

            for (BaseVehicle var31 : var0.getVehicles()) {
               if (var31 != var8
                  && !var31.isRemovedFromWorld()
                  && !(var31.getX() < Math.min(var1, var4) - 10.0F)
                  && !(var31.getX() > Math.max(var1, var4) + 10.0F)
                  && !(var31.getY() < Math.min(var2, var5) - 10.0F)
                  && !(var31.getY() > Math.max(var2, var5) + 10.0F)) {
                  for (RangedCoverGeometry.Shape var33 : vehicleShapes(var31)) {
                     var9.include(var33, var33.intersect(var1, var2, var3, var4, var5, var6));
                  }
               }
            }

            return var9;
         }
      } else {
         var9.unknown = true;
         return var9;
      }
   }

   private static void square(
      IsoCell var0,
      int var1,
      int var2,
      int var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      float var9,
      boolean var10,
      RangedCoverGeometry.Hit var11
   ) {
      IsoGridSquare var12 = var0.getGridSquare(var1, var2, var3);
      if (var12 == null) {
         IsoChunk var25 = var0.getChunkForGridSquare(var1, var2, var3);
         if (var25 == null || !var25.loaded || var3 <= var25.getMinLevel()) {
            var11.unknown = true;
         }
      } else {
         if (floor(var6) != floor(var9) && var12.TreatAsSolidFloor()) {
            RangedCoverGeometry.Shape var13 = box(var1, var2, var3 - 0.015F, var1 + 1.0F, var2 + 1.0F, var3 + 0.015F, 0.9F, var12);
            var11.include(var13, var13.intersect(var4, var5, var6, var7, var8, var9));
         }

         int var24 = var12.getObjects().size();
         if (var24 > 64) {
            var11.unknown = true;
         } else {
            boolean var14 = false;
            boolean var15 = false;

            for (int var16 = 0; var16 < var24; var16++) {
               IsoObject var17 = var12.getObjects().get(var16);
               if (var17 != null && var17.getSprite() != null) {
                  var14 |= var17.hasProperty(IsoFlagType.collideN)
                     || var17.hasProperty(IsoFlagType.doorN)
                     || var17.hasProperty(IsoFlagType.DoorWallN)
                     || var17.hasProperty(IsoFlagType.windowN)
                     || var17.hasProperty(IsoFlagType.WindowN)
                     || var17 instanceof IsoDoor && ((IsoDoor)var17).getNorth()
                     || var17 instanceof IsoWindow && ((IsoWindow)var17).getNorth()
                     || var17 instanceof IsoThumpable
                        && (((IsoThumpable)var17).isDoor() || ((IsoThumpable)var17).isWindowN() || ((IsoThumpable)var17).isWindowW())
                        && ((IsoThumpable)var17).getNorth();
                  var15 |= var17.hasProperty(IsoFlagType.collideW)
                     || var17.hasProperty(IsoFlagType.doorW)
                     || var17.hasProperty(IsoFlagType.DoorWallW)
                     || var17.hasProperty(IsoFlagType.windowW)
                     || var17.hasProperty(IsoFlagType.WindowW)
                     || var17 instanceof IsoDoor && !((IsoDoor)var17).getNorth()
                     || var17 instanceof IsoWindow && !((IsoWindow)var17).getNorth()
                     || var17 instanceof IsoThumpable
                        && (((IsoThumpable)var17).isDoor() || ((IsoThumpable)var17).isWindowN() || ((IsoThumpable)var17).isWindowW())
                        && !((IsoThumpable)var17).getNorth();
                  List<RangedCoverGeometry.Shape> var18 = objectShapes(var17);
                  boolean var19 = var17.hasProperty(IsoFlagType.blocksight)
                     || var17.hasProperty(IsoFlagType.solid)
                     || var17.hasProperty(IsoFlagType.solidtrans)
                     || var17.hasProperty(IsoFlagType.collideN)
                     || var17.hasProperty(IsoFlagType.collideW)
                     || var17.getProperty("PhysicsMesh") != null;
                  boolean var20 = var17.hasProperty(IsoFlagType.blocksight) || var17.hasProperty(IsoFlagType.solid);
                  boolean var21 = structural(var17);
                  if (var18.isEmpty() && (var21 || var10 && var20) && !openDoor(var17) && !var17.isDestroyed()) {
                     var11.unknown = true;
                  }

                  if (!var10
                     && var19
                     && !openDoor(var17)
                     && !var17.isDestroyed()
                     && (!var21 || !var18.isEmpty() && var18.stream().allMatch(var0x -> var0x.protection <= 0.0F))) {
                     var11.nonBlocking = true;
                  }

                  if (!var18.isEmpty() && var19 && var18.stream().allMatch(var1x -> var1x.maxZ - var3 < 0.9F)) {
                     var11.partial = true;
                  }

                  for (RangedCoverGeometry.Shape var23 : var18) {
                     if (!(var23.protection <= 0.0F) || var10 && var20) {
                        var11.include(var23, var23.intersect(var4, var5, var6, var7, var8, var9));
                     }
                  }
               }
            }

            if (!var14
               && var12.getProperties().has(IsoFlagType.collideN)
               && Float.isFinite(edge(var1, var2, var3, var3 + 1.0F, true, 0.0F, var12).intersect(var4, var5, var6, var7, var8, var9))) {
               var11.unknown = true;
            }

            if (!var15
               && var12.getProperties().has(IsoFlagType.collideW)
               && Float.isFinite(edge(var1, var2, var3, var3 + 1.0F, false, 0.0F, var12).intersect(var4, var5, var6, var7, var8, var9))) {
               var11.unknown = true;
            }
         }
      }
   }

   public static List<RangedCoverGeometry.Shape> objectShapes(IsoObject var0) {
      IsoGridSquare var1 = var0.getSquare();
      if (var1 != null && var0.getSprite() != null && !openDoor(var0)) {
         if ((!(var0 instanceof IsoDoor) || !var0.isDestroyed()) && (!(var0 instanceof IsoThumpable) || !var0.isDestroyed())) {
            int var2 = var1.getX();
            int var3 = var1.getY();
            int var4 = var1.getZ();
            boolean var5 = var0 instanceof IsoWindow
               || var0 instanceof IsoThumpable && (((IsoThumpable)var0).isWindowN() || ((IsoThumpable)var0).isWindowW())
               || var0.hasProperty(IsoFlagType.windowN)
               || var0.hasProperty(IsoFlagType.windowW)
               || var0.hasProperty(IsoFlagType.WindowN)
               || var0.hasProperty(IsoFlagType.WindowW);
            boolean var6 = var0 instanceof IsoDoor
               ? ((IsoDoor)var0).getNorth()
               : (
                  var0 instanceof IsoWindow
                     ? ((IsoWindow)var0).getNorth()
                     : (
                        var0 instanceof IsoThumpable && ((IsoThumpable)var0).isDoor()
                           ? ((IsoThumpable)var0).getNorth()
                           : var0.hasProperty(IsoFlagType.collideN) || var0.hasProperty(IsoFlagType.windowN) || var0.hasProperty(IsoFlagType.WindowN)
                     )
               );
            boolean var7 = var6 && (var5 || var0 instanceof IsoDoor || var0 instanceof IsoThumpable && ((IsoThumpable)var0).isDoor())
               || var0.hasProperty(IsoFlagType.collideN);
            boolean var8 = !var6 && (var5 || var0 instanceof IsoDoor || var0 instanceof IsoThumpable && ((IsoThumpable)var0).isDoor())
               || var0.hasProperty(IsoFlagType.collideW);
            ArrayList var9 = new ArrayList(3);
            if (var5 && var0 instanceof IsoWindow && ((IsoWindow)var0).isBarricaded()) {
               var9.add(edge(var2, var3, var4, var4 + 1.0F, var6, 0.65F, var0));
               return var9;
            } else if (var5) {
               var9.add(edge(var2, var3, var4, var4 + 0.3F, var6, 0.8F, var0));
               var9.add(edge(var2, var3, var4 + 0.85F, var4 + 1.0F, var6, 0.8F, var0));
               return var9;
            } else {
               String var10 = var0.getProperty("PhysicsShape");
               String var11 = var0.getProperty("PhysicsMesh");
               List<RangedCoverGeometry.Shape> var12 = meshes(var11 != null && !var11.contains(".") ? "Base." + var11 : var11);
               if (!var12.isEmpty()) {
                  boolean var17 = var0.hasProperty(IsoFlagType.transparentN) || var0.hasProperty(IsoFlagType.transparentW);
                  float var19 = structural(var0) && !var17 ? 0.55F : 0.0F;

                  for (RangedCoverGeometry.Shape var21 : var12) {
                     var9.add(var21.at(var2 + 0.5F, var3 + 0.5F, var4, var19, var0));
                  }

                  return var9;
               } else if (var11 != null && !var11.isBlank()) {
                  return var9;
               } else {
                  boolean var13 = !(var0 instanceof IsoDoor)
                     && (!(var0 instanceof IsoThumpable) || !((IsoThumpable)var0).isDoor())
                     && (
                        var0.hasProperty(IsoFlagType.doorN)
                           || var0.hasProperty(IsoFlagType.doorW)
                           || var0.hasProperty(IsoFlagType.DoorWallN)
                           || var0.hasProperty(IsoFlagType.DoorWallW)
                     );
                  if (var13) {
                     boolean var18 = var0.hasProperty(IsoFlagType.doorN) || var0.hasProperty(IsoFlagType.DoorWallN);
                     var9.add(edge(var2, var3, var4 + 0.85F, var4 + 1.0F, var18, 0.8F, var0));
                     return var9;
                  } else {
                     float var14 = var0.hasProperty(IsoFlagType.halfheight)
                        ? 0.5F
                        : (
                           var0.hasProperty(IsoFlagType.FloorHeightOneThird)
                              ? 0.33333334F
                              : (var0.hasProperty(IsoFlagType.FloorHeightTwoThirds) ? 0.6666667F : 1.0F)
                        );
                     boolean var15 = var0.hasProperty(IsoFlagType.transparentN) || var0.hasProperty(IsoFlagType.transparentW);
                     float var16 = var15 ? 0.0F : 0.8F;
                     if (var7) {
                        var9.add(edge(var2, var3, var4, var4 + var14, true, var16, var0));
                     }

                     if (var8) {
                        var9.add(edge(var2, var3, var4, var4 + var14, false, var16, var0));
                     }

                     if (!var9.isEmpty()) {
                        return var9;
                     } else {
                        if ("Solid".equals(var10) || var0.hasProperty(IsoFlagType.solid) || var0.hasProperty(IsoFlagType.solidtrans)) {
                           var9.add(box(var2, var3, var4, var2 + 1.0F, var3 + 1.0F, var4 + var14, 0.0F, var0));
                        }

                        return var9;
                     }
                  }
               }
            }
         } else {
            return List.of();
         }
      } else {
         return List.of();
      }
   }

   private static boolean openDoor(IsoObject var0) {
      return var0 instanceof IsoDoor && ((IsoDoor)var0).IsOpen()
         || var0 instanceof IsoThumpable && ((IsoThumpable)var0).isDoor() && ((IsoThumpable)var0).IsOpen();
   }

   private static boolean structural(IsoObject var0) {
      return var0 instanceof IsoDoor
         || var0 instanceof IsoWindow
         || var0 instanceof IsoThumpable && (((IsoThumpable)var0).isDoor() || ((IsoThumpable)var0).isWindowN() || ((IsoThumpable)var0).isWindowW())
         || var0.hasProperty(IsoFlagType.collideN)
         || var0.hasProperty(IsoFlagType.collideW)
         || var0.hasProperty(IsoFlagType.doorN)
         || var0.hasProperty(IsoFlagType.doorW)
         || var0.hasProperty(IsoFlagType.DoorWallN)
         || var0.hasProperty(IsoFlagType.DoorWallW)
         || var0.hasProperty(IsoFlagType.windowN)
         || var0.hasProperty(IsoFlagType.windowW)
         || var0.hasProperty(IsoFlagType.WindowN)
         || var0.hasProperty(IsoFlagType.WindowW)
         || var0.getProperty("PhysicsShape") != null && var0.getProperty("PhysicsShape").startsWith("Wall");
   }

   private static RangedCoverGeometry.Shape edge(float var0, float var1, float var2, float var3, boolean var4, float var5, Object var6) {
      return var4
         ? box(var0, var1 - 0.025F, var2, var0 + 1.0F, var1 + 0.025F, var3, var5, var6)
         : box(var0 - 0.025F, var1, var2, var0 + 0.025F, var1 + 1.0F, var3, var5, var6);
   }

   public static List<RangedCoverGeometry.Shape> vehicleShapes(BaseVehicle var0) {
      VehicleScript var1 = var0.getScript();
      if (var1 == null) {
         return List.of();
      } else {
         int var2 = var0.jniTransform.basis.hashCode();
         RangedCoverGeometry.VehicleCache var3 = VEHICLES.get(var0);
         if (var3 != null
            && var3.script == var1
            && var3.transform == var2
            && var3.x == var0.getX()
            && var3.y == var0.getY()
            && var3.z == var0.jniTransform.origin.y) {
            return var3.shapes;
         } else {
            ArrayList var4 = new ArrayList();
            WeakReference var5 = new WeakReference<>(var0);

            for (int var6 = 0; var6 < Math.min(32, var1.getPhysicsShapeCount()); var6++) {
               PhysicsShape var7 = var1.getPhysicsShape(var6);
               if (var7.type == 1) {
                  Vector3f var16 = var7.extents;
                  float[] var18 = corners(-var16.x / 2.0F, -var16.y / 2.0F, -var16.z / 2.0F, var16.x / 2.0F, var16.y / 2.0F, var16.z / 2.0F);
                  Matrix4f var19 = new Matrix4f()
                     .translationRotateScale(
                        var7.offset,
                        new Quaternionf()
                           .rotationXYZ((float)Math.toRadians(var7.rotate.x), (float)Math.toRadians(var7.rotate.y), (float)Math.toRadians(var7.rotate.z)),
                        1.0F
                     );
                  transform(var18, var19, false);
                  vehicleTransform(var0, var18);
                  RangedCoverGeometry.Shape var21 = convex(var18, 0.6F, var5);
                  if (var21 != null) {
                     var4.add(var21);
                  }
               } else if (var7.type == 2) {
                  float[] var15 = new float[]{var7.offset.x, var7.offset.y, var7.offset.z};
                  vehicleTransform(var0, var15);
                  var4.add(sphere(var15[0], var15[1], var15[2], var7.radius, var7.radius, var7.radius / 2.44949F, 0.6F, var5));
               } else if (var7.type == 3) {
                  for (RangedCoverGeometry.Shape var9 : meshes(var7.physicsShapeScript)) {
                     float[] var10 = (float[])var9.points.clone();

                     for (byte var11 = 0; var11 < var10.length; var11 += 3) {
                        float var12 = var10[var11 + 1];
                        var10[var11] *= var1.getModelScale();
                        var10[var11 + 1] = var10[var11 + 2] * 2.44949F * var1.getModelScale();
                        var10[var11 + 2] = var12 * var1.getModelScale();
                     }

                     vehicleTransform(var0, var10);
                     RangedCoverGeometry.Shape var20 = convex(var10, 0.55F, var5);
                     if (var20 != null) {
                        var4.add(var20);
                     }
                  }
               }
            }

            if (var4.isEmpty() && var1.hasPhysicsChassisShape()) {
               Vector3f var13 = var1.getPhysicsChassisShape();
               float[] var14 = corners(-var13.x / 2.0F, -var13.y / 2.0F, -var13.z / 2.0F, var13.x / 2.0F, var13.y / 2.0F, var13.z / 2.0F);
               vehicleTransform(var0, var14);
               RangedCoverGeometry.Shape var17 = convex(var14, 0.4F, var5);
               if (var17 != null) {
                  var4.add(var17);
               }
            }

            VEHICLES.put(var0, new RangedCoverGeometry.VehicleCache(var1, var2, var0.getX(), var0.getY(), var0.jniTransform.origin.y, var4));
            return var4;
         }
      }
   }

   private static void vehicleTransform(BaseVehicle var0, float[] var1) {
      physicsToWorld(var1, var0.jniTransform, WorldSimulation.instance.offsetX, WorldSimulation.instance.offsetY);
   }

   static void physicsToWorld(float[] var0, Transform var1, float var2, float var3) {
      Vector3f var4 = new Vector3f();

      for (byte var5 = 0; var5 < var0.length; var5 += 3) {
         var1.basis.transform(new Vector3f(var0[var5], var0[var5 + 1], var0[var5 + 2]), var4);
         var0[var5] = var4.x + var1.origin.x + var2;
         var0[var5 + 1] = var4.z + var1.origin.z + var3;
         var0[var5 + 2] = (var4.y + var1.origin.y) / 2.44949F;
      }
   }

   private static void transform(float[] var0, Matrix4f var1, boolean var2) {
      Vector3f var3 = new Vector3f();

      for (byte var4 = 0; var4 < var0.length; var4 += 3) {
         var1.transformPosition(var0[var4], var0[var4 + 1], var0[var4 + 2], var3);
         var0[var4] = var3.x;
         var0[var4 + 1] = var2 ? var3.z : var3.y;
         var0[var4 + 2] = var2 ? var3.y / 2.44949F : var3.z;
      }
   }

   private static List<RangedCoverGeometry.Shape> meshes(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         PhysicsShapeScript var1 = ScriptManager.instance.getPhysicsShape(var0);
         if (var1 != null && PhysicsShapeAssetManager.instance != null) {
            zombie.core.physics.PhysicsShape var2 = (zombie.core.physics.PhysicsShape)PhysicsShapeAssetManager.instance.getAssetTable().get(var1.meshName);
            if (var2 != null && var2.isReady()) {
               RangedCoverGeometry.MeshCache var3 = MESHES.get(var0);
               if (var3 != null && var3.asset == var2 && var3.version == var2.modificationCount) {
                  return var3.shapes;
               } else {
                  ArrayList var4 = new ArrayList();

                  for (OneMesh var6 : var2.meshes) {
                     if (var6.points != null && var6.points.length <= 3072) {
                        Quaternionf var7 = new Quaternionf()
                           .rotationXYZ((float)Math.toRadians(var1.rotate.x), (float)Math.toRadians(var1.rotate.y), (float)Math.toRadians(var1.rotate.z));
                        Matrix4f var8 = new Matrix4f().translationRotateScale(var1.translate, var7, var1.scale);
                        if (var6.transform != null) {
                           var8.mul(new Matrix4f(var6.transform).transpose());
                        }

                        float[] var9 = (float[])var6.points.clone();
                        transform(var9, var8, true);
                        RangedCoverGeometry.Shape var10 = convex(var9, 0.55F, null);
                        if (var10 != null) {
                           var4.add(var10);
                        }
                     }
                  }

                  if (MESHES.size() >= 256) {
                     MESHES.remove(MESHES.keySet().iterator().next());
                  }

                  MESHES.put(var0, new RangedCoverGeometry.MeshCache(var2, var2.modificationCount, var4));
                  return var4;
               }
            } else {
               return List.of();
            }
         } else {
            return List.of();
         }
      } else {
         return List.of();
      }
   }

   public static RangedCoverGeometry.Shape box(float var0, float var1, float var2, float var3, float var4, float var5, float var6, Object var7) {
      return new RangedCoverGeometry.Shape(
         new float[]{
            -1.0F,
            0.0F,
            0.0F,
            var0,
            1.0F,
            0.0F,
            0.0F,
            -var3,
            0.0F,
            -1.0F,
            0.0F,
            var1,
            0.0F,
            1.0F,
            0.0F,
            -var4,
            0.0F,
            0.0F,
            -1.0F,
            var2,
            0.0F,
            0.0F,
            1.0F,
            -var5
         },
         new float[]{var0, var1, var2, var3, var4, var5},
         var6,
         var7
      );
   }

   public static RangedCoverGeometry.Shape sphere(float var0, float var1, float var2, float var3, float var4, float var5, float var6, Object var7) {
      RangedCoverGeometry.Shape var8 = box(var0 - var3, var1 - var4, var2 - var5, var0 + var3, var1 + var4, var2 + var5, var6, var7);
      var8.sphere = new float[]{var0, var1, var2, var3, var4, var5};
      return var8;
   }

   private static float intersectSphere(float[] var0, float var1, float var2, float var3, float var4, float var5, float var6) {
      float var7 = (var1 - var0[0]) / var0[3];
      float var8 = (var2 - var0[1]) / var0[4];
      float var9 = (var3 - var0[2]) / var0[5];
      float var10 = (var4 - var1) / var0[3];
      float var11 = (var5 - var2) / var0[4];
      float var12 = (var6 - var3) / var0[5];
      float var13 = var10 * var10 + var11 * var11 + var12 * var12;
      float var14 = var7 * var10 + var8 * var11 + var9 * var12;
      float var15 = var7 * var7 + var8 * var8 + var9 * var9 - 1.0F;
      float var16 = var14 * var14 - var13 * var15;
      if (!(var13 <= 5.0E-4F) && !(var16 < 0.0F)) {
         float var17 = (-var14 - (float)Math.sqrt(var16)) / var13;
         float var18 = (-var14 + (float)Math.sqrt(var16)) / var13;
         if (!(var18 < 0.0F) && !(var17 > 1.0F)) {
            return var17 <= 5.0E-4F ? 0.001F : var17;
         } else {
            return Float.NaN;
         }
      } else {
         return Float.NaN;
      }
   }

   static float[] corners(float var0, float var1, float var2, float var3, float var4, float var5) {
      float[] var6 = new float[24];

      for (int var7 = 0; var7 < 8; var7++) {
         var6[var7 * 3] = (var7 & 1) == 0 ? var0 : var3;
         var6[var7 * 3 + 1] = (var7 & 2) == 0 ? var1 : var4;
         var6[var7 * 3 + 2] = (var7 & 4) == 0 ? var2 : var5;
      }

      return var6;
   }

   public static float intersectPlanes(float[] var0, float var1, float var2, float var3, float var4, float var5, float var6) {
      if (finite(var1, var2, var3, var4, var5, var6) && var0 != null && var0.length >= 16) {
         float var7 = 0.0F;
         float var8 = 1.0F;

         for (byte var9 = 0; var9 < var0.length; var9 += 4) {
            float var10 = var0[var9] * var1 + var0[var9 + 1] * var2 + var0[var9 + 2] * var3 + var0[var9 + 3];
            float var11 = var0[var9] * (var4 - var1) + var0[var9 + 1] * (var5 - var2) + var0[var9 + 2] * (var6 - var3);
            if (Math.abs(var11) < 5.0E-4F) {
               if (var10 > 5.0E-4F) {
                  return Float.NaN;
               }
            } else {
               float var12 = -var10 / var11;
               if (var11 < 0.0F) {
                  var7 = Math.max(var7, var12);
               } else {
                  var8 = Math.min(var8, var12);
               }

               if (var7 > var8 + 5.0E-4F) {
                  return Float.NaN;
               }
            }
         }

         return var7 <= 5.0E-4F && var8 > 5.0E-4F ? 0.001F : var7;
      } else {
         return Float.NaN;
      }
   }

   public static RangedCoverGeometry.Shape convex(float[] var0, float var1, Object var2) {
      ArrayList<Vector3f> var3 = new ArrayList();

      for (byte var4 = 0; var0 != null && var4 + 2 < var0.length; var4 += 3) {
         Vector3f var5 = new Vector3f(var0[var4], var0[var4 + 1], var0[var4 + 2]);
         if (!var5.isFinite()) {
            return null;
         }

         boolean var6 = false;
         Iterator var7 = var3.iterator();

         while (true) {
            if (var7.hasNext()) {
               Vector3f var8 = (Vector3f)var7.next();
               if (!(var8.distanceSquared(var5) < 2.5000003E-7F)) {
                  continue;
               }

               var6 = true;
            }

            if (!var6) {
               var3.add(var5);
            }

            if (var3.size() > 256) {
               return null;
            }
            break;
         }
      }

      if (var3.size() < 4) {
         return null;
      } else {
         int var19 = 1;
         int var20 = -1;
         int var21 = -1;
         Vector3f var22 = (Vector3f)var3.get(0);

         for (int var23 = 2; var23 < var3.size(); var23++) {
            if (var22.distanceSquared((Vector3fc)var3.get(var23)) > var22.distanceSquared((Vector3fc)var3.get(var19))) {
               var19 = var23;
            }
         }

         Vector3f var24 = new Vector3f((Vector3fc)var3.get(var19)).sub(var22);
         float var9 = 5.0E-4F;

         for (int var10 = 1; var10 < var3.size(); var10++) {
            float var11 = new Vector3f((Vector3fc)var3.get(var10)).sub(var22).cross(var24).lengthSquared();
            if (var11 > var9) {
               var9 = var11;
               var20 = var10;
            }
         }

         if (var20 < 0) {
            return null;
         } else {
            Vector3f var25 = new Vector3f((Vector3fc)var3.get(var20)).sub(var22).cross(var24).normalize();
            float var26 = 5.0E-4F;

            for (int var12 = 1; var12 < var3.size(); var12++) {
               float var13 = Math.abs(new Vector3f((Vector3fc)var3.get(var12)).sub(var22).dot(var25));
               if (var13 > var26) {
                  var26 = var13;
                  var21 = var12;
               }
            }

            if (var21 < 0) {
               return null;
            } else {
               Vector3f var27 = new Vector3f(var22).add((Vector3fc)var3.get(var19)).add((Vector3fc)var3.get(var20)).add((Vector3fc)var3.get(var21)).div(4.0F);
               ArrayList var28 = new ArrayList();
               var28.add(new RangedCoverGeometry.Face(0, var19, var20, var3, var27));
               var28.add(new RangedCoverGeometry.Face(0, var21, var19, var3, var27));
               var28.add(new RangedCoverGeometry.Face(0, var20, var21, var3, var27));
               var28.add(new RangedCoverGeometry.Face(var19, var21, var20, var3, var27));

               for (int var14 = 0; var14 < var3.size(); var14++) {
                  ArrayList<int[]> var15 = new ArrayList();

                  for (int var16 = var28.size() - 1; var16 >= 0; var16--) {
                     RangedCoverGeometry.Face var17 = (RangedCoverGeometry.Face)var28.get(var16);
                     if (!(var17.distance((Vector3f)var3.get(var14)) <= 5.0E-4F)) {
                        edge(var15, var17.a, var17.b);
                        edge(var15, var17.b, var17.c);
                        edge(var15, var17.c, var17.a);
                        var28.remove(var16);
                     }
                  }

                  for (int[] var36 : var15) {
                     RangedCoverGeometry.Face var18 = new RangedCoverGeometry.Face(var36[0], var36[1], var14, var3, var27);
                     if (var18.normal.isFinite()) {
                        var28.add(var18);
                     }
                  }

                  if (var28.size() > 512) {
                     return null;
                  }
               }

               float[] var29 = new float[var28.size() * 4];

               for (int var30 = 0; var30 < var28.size(); var30++) {
                  RangedCoverGeometry.Face var33 = (RangedCoverGeometry.Face)var28.get(var30);
                  var29[var30 * 4] = var33.normal.x;
                  var29[var30 * 4 + 1] = var33.normal.y;
                  var29[var30 * 4 + 2] = var33.normal.z;
                  var29[var30 * 4 + 3] = var33.offset;
               }

               float[] var31 = new float[]{
                  Float.POSITIVE_INFINITY,
                  Float.POSITIVE_INFINITY,
                  Float.POSITIVE_INFINITY,
                  Float.NEGATIVE_INFINITY,
                  Float.NEGATIVE_INFINITY,
                  Float.NEGATIVE_INFINITY
               };

               for (Vector3f var37 : var3) {
                  var31[0] = Math.min(var31[0], var37.x);
                  var31[1] = Math.min(var31[1], var37.y);
                  var31[2] = Math.min(var31[2], var37.z);
                  var31[3] = Math.max(var31[3], var37.x);
                  var31[4] = Math.max(var31[4], var37.y);
                  var31[5] = Math.max(var31[5], var37.z);
               }

               RangedCoverGeometry.Shape var35 = new RangedCoverGeometry.Shape(var29, var31, var1, var2);
               var35.points = (float[])var0.clone();
               return var35;
            }
         }
      }
   }

   private static void edge(ArrayList<int[]> var0, int var1, int var2) {
      for (int var3 = 0; var3 < var0.size(); var3++) {
         int[] var4 = (int[])var0.get(var3);
         if (var4[0] == var2 && var4[1] == var1) {
            var0.remove(var3);
            return;
         }
      }

      var0.add(new int[]{var1, var2});
   }

   private static int floor(float var0) {
      return (int)Math.floor(var0);
   }

   private static float boundary(float var0, float var1, int var2, int var3) {
      return var1 == 0.0F ? Float.POSITIVE_INFINITY : (var2 + (var3 > 0 ? 1 : 0) - var0) / var1;
   }

   private static boolean finite(float... var0) {
      for (float var4 : var0) {
         if (!Float.isFinite(var4)) {
            return false;
         }
      }

      return true;
   }

   private static final class Face {
      final int a;
      final int b;
      final int c;
      final Vector3f normal;
      final float offset;

      Face(int var1, int var2, int var3, List<Vector3f> var4, Vector3f var5) {
         Vector3f var6 = (Vector3f)var4.get(var1);
         this.normal = new Vector3f((Vector3fc)var4.get(var2)).sub(var6).cross(new Vector3f((Vector3fc)var4.get(var3)).sub(var6)).normalize();
         if (new Vector3f(var5).sub(var6).dot(this.normal) > 0.0F) {
            int var7 = var2;
            var2 = var3;
            var3 = var7;
            this.normal.negate();
         }

         this.a = var1;
         this.b = var2;
         this.c = var3;
         this.offset = -this.normal.dot(var6);
      }

      float distance(Vector3f var1) {
         return this.normal.dot(var1) + this.offset;
      }
   }

   public static final class Hit {
      public boolean blocked;
      public boolean unknown;
      public boolean partial;
      public boolean nonBlocking;
      public float protection;
      public float distance = Float.POSITIVE_INFINITY;
      public Object source;

      private void include(RangedCoverGeometry.Shape var1, float var2) {
         if (Float.isFinite(var2) && !(var2 <= 5.0E-4F) && !(var2 >= 0.9995F)) {
            this.blocked = true;
            if (var1.protection > this.protection) {
               this.protection = var1.protection;
               this.source = var1.source instanceof WeakReference ? ((WeakReference)var1.source).get() : var1.source;
            }

            this.distance = Math.min(this.distance, var2);
         }
      }
   }

   private static final class MeshCache {
      final zombie.core.physics.PhysicsShape asset;
      final int version;
      final List<RangedCoverGeometry.Shape> shapes;

      MeshCache(zombie.core.physics.PhysicsShape var1, int var2, List<RangedCoverGeometry.Shape> var3) {
         this.asset = var1;
         this.version = var2;
         this.shapes = var3;
      }
   }

   public static final class Shape {
      public final float[] planes;
      public float[] points;
      public float[] sphere;
      public final float minX;
      public final float minY;
      public final float minZ;
      public final float maxX;
      public final float maxY;
      public final float maxZ;
      public final float protection;
      public final Object source;

      Shape(float[] var1, float[] var2, float var3, Object var4) {
         this.planes = var1;
         this.minX = var2[0];
         this.minY = var2[1];
         this.minZ = var2[2];
         this.maxX = var2[3];
         this.maxY = var2[4];
         this.maxZ = var2[5];
         this.protection = var3;
         this.source = var4;
      }

      float intersect(float var1, float var2, float var3, float var4, float var5, float var6) {
         return this.sphere != null
            ? RangedCoverGeometry.intersectSphere(this.sphere, var1, var2, var3, var4, var5, var6)
            : RangedCoverGeometry.intersectPlanes(this.planes, var1, var2, var3, var4, var5, var6);
      }

      RangedCoverGeometry.Shape at(float var1, float var2, float var3, float var4, Object var5) {
         float[] var6 = (float[])this.planes.clone();

         for (byte var7 = 0; var7 < var6.length; var7 += 4) {
            var6[var7 + 3] = var6[var7 + 3] - (var6[var7] * var1 + var6[var7 + 1] * var2 + var6[var7 + 2] * var3);
         }

         return new RangedCoverGeometry.Shape(
            var6, new float[]{this.minX + var1, this.minY + var2, this.minZ + var3, this.maxX + var1, this.maxY + var2, this.maxZ + var3}, var4, var5
         );
      }
   }

   private static final class VehicleCache {
      final VehicleScript script;
      final int transform;
      final float x;
      final float y;
      final float z;
      final List<RangedCoverGeometry.Shape> shapes;

      VehicleCache(VehicleScript var1, int var2, float var3, float var4, float var5, List<RangedCoverGeometry.Shape> var6) {
         this.script = var1;
         this.transform = var2;
         this.x = var3;
         this.y = var4;
         this.z = var5;
         this.shapes = var6;
      }
   }
}
