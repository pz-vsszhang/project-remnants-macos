package npcfw.tasks;

import npcfw.nav.NavGrid;
import npcfw.nav.NavPath;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;

public final class NPCMoveTargets {
   public static final String EXTRA_INTERACTION_TARGET = "npcfw.move.interactionTarget";
   public static final String EXTRA_ALLOW_TARGET_SQUARE = "npcfw.move.allowTargetSquare";
   public static final String EXTRA_WALK_ONLY = "npcfw.move.walkOnly";
   public static final String EXTRA_PRECISE_ARRIVAL = "npcfw.move.preciseArrival";
   public static final String EXTRA_LEISURE_PACE = "npcfw.move.leisurePace";
   public static final String EXTRA_FACING_X = "npcfw.move.facingX";
   public static final String EXTRA_FACING_Y = "npcfw.move.facingY";
   public static final float DEFAULT_INTERACTION_DIST_SQ = 2.25F;
   private static final int[][] ADJACENT_OFFSETS = new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}, {1, -1}, {1, 1}, {-1, 1}, {-1, -1}};

   private NPCMoveTargets() {
   }

   public static NPCTask moveToInteractionPoint(NPCMoveTargets.Point var0, String var1) {
      if (var0 == null) {
         return null;
      } else {
         NPCTask var2 = new NPCTask("MoveToSmart", var0.x, var0.y, var0.z);
         if (var1 != null && !var1.isEmpty()) {
            var2.setExtra("source", var1);
         }

         return markInteractionTarget(var2, true);
      }
   }

   public static NPCTask moveToPreciseInteractionPoint(NPCMoveTargets.Point var0, String var1) {
      return markPreciseArrival(moveToInteractionPoint(var0, var1));
   }

   public static NPCTask moveToInteractableTile(int var0, int var1, int var2, String var3, boolean var4) {
      NPCTask var5 = new NPCTask("MoveToSmart", var0 + 0.5F, var1 + 0.5F, var2);
      if (var3 != null && !var3.isEmpty()) {
         var5.setExtra("source", var3);
      }

      return markInteractionTarget(var5, var4);
   }

   public static NPCTask markInteractionTarget(NPCTask var0, boolean var1) {
      if (var0 == null) {
         return null;
      } else {
         var0.setExtra("npcfw.move.interactionTarget", true);
         var0.setExtra("npcfw.move.allowTargetSquare", var1);
         return var0;
      }
   }

   public static boolean isInteractionTarget(NPCTask var0) {
      return var0 != null && Boolean.TRUE.equals(var0.getExtra("npcfw.move.interactionTarget"));
   }

   public static boolean allowTargetSquare(NPCTask var0, boolean var1) {
      if (var0 == null) {
         return var1;
      } else {
         Object var2 = var0.getExtra("npcfw.move.allowTargetSquare");
         return var2 instanceof Boolean ? (Boolean)var2 : var1;
      }
   }

   public static NPCTask markWalkOnly(NPCTask var0) {
      if (var0 != null) {
         var0.setExtra("npcfw.move.walkOnly", true);
      }

      return var0;
   }

   public static boolean isWalkOnly(NPCTask var0) {
      return var0 != null && Boolean.TRUE.equals(var0.getExtra("npcfw.move.walkOnly"));
   }

   public static NPCTask markLeisurePace(NPCTask var0) {
      markWalkOnly(var0);
      if (var0 != null) {
         var0.setExtra("npcfw.move.leisurePace", true);
      }

      return var0;
   }

   public static boolean usesLeisurePace(NPCTask var0) {
      return var0 != null && var0.isActive() && Boolean.TRUE.equals(var0.getExtra("npcfw.move.leisurePace"));
   }

   public static NPCTask markPreciseArrival(NPCTask var0) {
      if (var0 != null) {
         var0.setExtra("npcfw.move.preciseArrival", true);
      }

      return var0;
   }

   public static NPCTask faceWhileApproaching(NPCTask var0, float var1, float var2) {
      if (var0 != null) {
         var0.setExtra("npcfw.move.facingX", var1);
         var0.setExtra("npcfw.move.facingY", var2);
      }

      return var0;
   }

   public static boolean hasFacingPoint(NPCTask var0) {
      return var0 != null && var0.getExtra("npcfw.move.facingX") instanceof Number && var0.getExtra("npcfw.move.facingY") instanceof Number;
   }

   public static float facingX(NPCTask var0) {
      return ((Number)var0.getExtra("npcfw.move.facingX")).floatValue();
   }

   public static float facingY(NPCTask var0) {
      return ((Number)var0.getExtra("npcfw.move.facingY")).floatValue();
   }

   public static boolean requiresPreciseArrival(NPCTask var0) {
      return var0 != null && Boolean.TRUE.equals(var0.getExtra("npcfw.move.preciseArrival"));
   }

   public static NPCMoveTargets.Point resolveInteractionPoint(IsoPlayer var0, float var1, float var2, float var3, boolean var4) {
      return resolveInteractionPoint(var0, (int)Math.floor(var1), (int)Math.floor(var2), NavGrid.levelOf(var3), var4);
   }

   public static NPCMoveTargets.Point resolveInteractionPoint(IsoPlayer var0, int var1, int var2, int var3, boolean var4) {
      IsoCell var5 = IsoWorld.instance != null ? IsoWorld.instance.currentCell : null;
      if (var5 == null && var0 != null) {
         var5 = var0.getCell();
      }

      if (var5 != null && var0 != null) {
         if (var4 && isStandable(var5, var0, var1, var2, var3)) {
            return new NPCMoveTargets.Point(var1 + 0.5F, var2 + 0.5F, var3);
         } else {
            NPCMoveTargets.Point var6 = null;
            float var7 = Float.MAX_VALUE;

            for (int[] var11 : ADJACENT_OFFSETS) {
               int var12 = var1 + var11[0];
               int var13 = var2 + var11[1];
               if (isStandable(var5, var0, var12, var13, var3) && canInteractFrom(var5.getGridSquare(var12, var13, var3), var5.getGridSquare(var1, var2, var3))
                  )
                {
                  float var14 = var12 + 0.5F;
                  float var15 = var13 + 0.5F;
                  float var16 = distanceSq(var0.getX(), var0.getY(), var14, var15);
                  if (NavGrid.levelOf(var0) == var3 && NavPath.lineWalkable(var0.getX(), var0.getY(), var14, var15, var3)) {
                     var16 -= 1000000.0F;
                  }

                  if (var16 < var7) {
                     var7 = var16;
                     var6 = new NPCMoveTargets.Point(var14, var15, var3);
                  }
               }
            }

            return var6;
         }
      } else {
         return null;
      }
   }

   public static boolean canInteractFrom(IsoGridSquare var0, IsoGridSquare var1) {
      if (var0 != null && var1 != null) {
         if (var0.getZ() != var1.getZ()) {
            return false;
         } else {
            int var2 = var1.getX() - var0.getX();
            int var3 = var1.getY() - var0.getY();
            int var4 = Math.abs(var2) + Math.abs(var3);
            if (var4 == 0) {
               return true;
            } else if (var4 != 1) {
               return false;
            } else {
               try {
                  if (var0.isWindowTo(var1) || var1.isWindowTo(var0)) {
                     return false;
                  } else {
                     return var0.isBlockedTo(var1) || var1.isBlockedTo(var0) ? false : var0.canReachTo(var1) && var1.canReachTo(var0);
                  }
               } catch (Throwable var6) {
                  return false;
               }
            }
         }
      } else {
         return false;
      }
   }

   public static boolean isAtPoint(IsoPlayer var0, NPCMoveTargets.Point var1, float var2) {
      return var0 != null && isAtInteractionPoint(var0.getX(), var0.getY(), NavGrid.levelOf(var0), var1, var2);
   }

   public static boolean isAtInteractionPoint(float var0, float var1, int var2, NPCMoveTargets.Point var3, float var4) {
      return var3 != null && isOnTargetTile(var0, var1, var2, var3.x, var3.y, var3.z);
   }

   public static boolean isOnTargetTile(IsoPlayer var0, float var1, float var2, int var3) {
      return var0 != null && isOnTargetTile(var0.getX(), var0.getY(), NavGrid.levelOf(var0), var1, var2, var3);
   }

   public static boolean isOnTargetTile(float var0, float var1, int var2, float var3, float var4, int var5) {
      return var2 == var5 && (int)Math.floor(var0) == (int)Math.floor(var3) && (int)Math.floor(var1) == (int)Math.floor(var4);
   }

   public static boolean segmentIntersectsTargetTile(float var0, float var1, float var2, float var3, float var4, float var5) {
      if (Float.isFinite(var0) && Float.isFinite(var1) && Float.isFinite(var2) && Float.isFinite(var3) && Float.isFinite(var4) && Float.isFinite(var5)) {
         float var6 = (float)Math.floor(var4) + 0.001F;
         float var7 = (float)Math.floor(var5) + 0.001F;
         float var8 = var6 + 0.998F;
         float var9 = var7 + 0.998F;
         float var10 = var2 - var0;
         float var11 = var3 - var1;
         float var12 = 0.0F;
         float var13 = 1.0F;
         if (Math.abs(var10) <= 1.0E-6F) {
            if (var0 < var6 || var0 > var8) {
               return false;
            }
         } else {
            float var14 = (var6 - var0) / var10;
            float var15 = (var8 - var0) / var10;
            if (var14 > var15) {
               float var16 = var14;
               var14 = var15;
               var15 = var16;
            }

            var12 = Math.max(var12, var14);
            var13 = Math.min(var13, var15);
            if (var12 > var13) {
               return false;
            }
         }

         if (!(Math.abs(var11) <= 1.0E-6F)) {
            float var19 = (var7 - var1) / var11;
            float var20 = (var9 - var1) / var11;
            if (var19 > var20) {
               float var21 = var19;
               var19 = var20;
               var20 = var21;
            }

            var12 = Math.max(var12, var19);
            var13 = Math.min(var13, var20);
            return var12 <= var13;
         } else {
            return var1 >= var7 && var1 <= var9;
         }
      } else {
         return false;
      }
   }

   public static float distanceSq(float var0, float var1, float var2, float var3) {
      float var4 = var0 - var2;
      float var5 = var1 - var3;
      return var4 * var4 + var5 * var5;
   }

   private static boolean isStandable(IsoCell var0, IsoPlayer var1, int var2, int var3, int var4) {
      IsoGridSquare var5 = var0.getGridSquare(var2, var3, var4);
      if (var5 == null) {
         return false;
      } else {
         boolean var6 = (int)Math.floor(var1.getX()) == var2 && (int)Math.floor(var1.getY()) == var3 && NavGrid.levelOf(var1) == var4;
         if (!var6 && !var5.isFree(true)) {
            return false;
         } else {
            try {
               return var6 || var1.canStandAt(var2 + 0.5F, var3 + 0.5F, var4);
            } catch (Throwable var8) {
               return var6 || var5.hasFloor();
            }
         }
      }
   }

   public static final class Point {
      public final float x;
      public final float y;
      public final int z;

      public Point(float var1, float var2, int var3) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
      }
   }
}
