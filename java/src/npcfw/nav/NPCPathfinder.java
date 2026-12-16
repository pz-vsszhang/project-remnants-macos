package npcfw.nav;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import npcfw.tasks.NPCMoveTargets;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoGridSquare;

public final class NPCPathfinder {
   private static final int DEFAULT_MAX_NODES = 1800;
   private static final int MULTI_LEVEL_NODE_BONUS = 2600;
   private static final int DISTANCE_NODE_BONUS_CAP = 2200;
   private static final int MAX_NODE_BUDGET = 9000;
   private static final int CARDINAL_COST = 10;
   private static final int DIAGONAL_COST = 14;
   private static final int STAIR_COST = 50;
   private static final int STAIR_VERTICAL_HEURISTIC = 10;
   private static final long FAILED_QUERY_CACHE_NS = 250000000L;
   private static final WeakHashMap<IsoPlayer, NPCPathfinder.FailedQuery> FAILED_QUERIES = new WeakHashMap<>();
   private static final int[] DX = new int[]{1, -1, 0, 0, 1, 1, -1, -1};
   private static final int[] DY = new int[]{0, 0, 1, -1, 1, -1, 1, -1};

   private NPCPathfinder() {
   }

   public static NavPath findPath(int var0, int var1, int var2, int var3, int var4, int var5) {
      return findPath(null, var0, var1, var2, var3, var4, var5, defaultMaxNodes(var0, var1, var2, var3, var4, var5));
   }

   public static NavPath findPath(IsoPlayer var0, int var1, int var2, int var3, int var4, int var5, int var6) {
      return findPath(var0, var1, var2, var3, var4, var5, var6, defaultMaxNodes(var1, var2, var3, var4, var5, var6));
   }

   public static NavPath findPath(int var0, int var1, int var2, int var3, int var4, int var5, int var6) {
      return findPath(null, var0, var1, var2, var3, var4, var5, var6);
   }

   public static NavPath findPath(IsoPlayer var0, int var1, int var2, int var3, int var4, int var5, int var6, int var7) {
      long var8 = System.nanoTime();
      if (var0 != null && recentlyFailed(var0, var1, var2, var3, var4, var5, var6, var7, var8)) {
         return null;
      } else {
         NavPath var10 = findPathNow(var0, var1, var2, var3, var4, var5, var6, var7);
         if (var0 != null) {
            synchronized (FAILED_QUERIES) {
               if (var10 == null) {
                  FAILED_QUERIES.put(var0, new NPCPathfinder.FailedQuery(var1, var2, var3, var4, var5, var6, var7, var8));
               } else {
                  FAILED_QUERIES.remove(var0);
               }
            }
         }

         return var10;
      }
   }

   public static boolean canPlanRoute(IsoPlayer var0, int var1, int var2, int var3, int var4, int var5, int var6) {
      return canPlanRoute(var0, var1, var2, var3, var4, var5, var6, defaultMaxNodes(var1, var2, var3, var4, var5, var6));
   }

   public static boolean canPlanRoute(IsoPlayer var0, int var1, int var2, int var3, int var4, int var5, int var6, int var7) {
      if (NavGrid.getSquare(var4, var5, var6) == null) {
         return false;
      } else if (var1 == var4 && var2 == var5 && var3 == var6) {
         return true;
      } else {
         return recentlyFailed(var0, var1, var2, var3, var4, var5, var6, var7, System.nanoTime())
            ? false
            : !NavMover.reserveSearchSlot() || findPath(var0, var1, var2, var3, var4, var5, var6, var7) != null;
      }
   }

   public static boolean canReachNow(IsoPlayer var0, int var1, int var2, int var3, int var4, int var5, int var6) {
      if (NavGrid.getSquare(var4, var5, var6) == null) {
         return false;
      } else if (var3 == var6 && NavPath.lineWalkable(var0.getX(), var0.getY(), var4 + 0.5F, var5 + 0.5F, var6)) {
         return true;
      } else {
         int var7 = defaultMaxNodes(var1, var2, var3, var4, var5, var6);
         return recentlyFailed(var0, var1, var2, var3, var4, var5, var6, var7, System.nanoTime())
            ? false
            : NavMover.reserveSearchSlot() && findPath(var0, var1, var2, var3, var4, var5, var6, var7) != null;
      }
   }

   private static NavPath findPathNow(IsoPlayer var0, int var1, int var2, int var3, int var4, int var5, int var6, int var7) {
      IsoGridSquare var8 = NavGrid.getSquare(var1, var2, var3);
      IsoGridSquare var9 = NavGrid.getSquare(var4, var5, var6);
      if (var8 != null && var9 != null) {
         ArrayList var10 = new ArrayList();
         if (!NavGrid.isWalkable(var8)) {
            IsoGridSquare var11 = nearestWalkable(var1, var2, var3, var4, var5);
            if (var11 == null) {
               return null;
            }

            var8 = var11;
         }

         if (var9.HasStairs()) {
            var9 = stairGoalAnchor(var9, var8);
            if (var9 == null) {
               return null;
            }
         } else if (!NavGrid.isNavigationFloor(var9)) {
            for (int var13 = 0; var13 < 4; var13++) {
               IsoGridSquare var12 = NavGrid.getSquare(var4 + DX[var13], var5 + DY[var13], var6);
               if (NavGrid.isNavigationFloor(var12) && NPCMoveTargets.canInteractFrom(var12, var9)) {
                  var10.add(var12);
               }
            }

            if (var10.isEmpty()) {
               return null;
            }
         }

         if (var10.isEmpty()) {
            var10.add(var9);
         }

         if (var10.contains(var8)) {
            ArrayList var15 = new ArrayList();
            NavPath.Waypoint var16 = centerOf(var8);
            var15.add(new NavPath.Waypoint(var16.x, var16.y, var16.z, true));
            return new NavPath(var15, true, false);
         } else {
            NPCPathfinder.Search var14 = new NPCPathfinder.Search(var0, var8, var10, null, null, var7);
            var14.advance(var7);
            return var14.path();
         }
      } else {
         return null;
      }
   }

   private static boolean recentlyFailed(IsoPlayer var0, int var1, int var2, int var3, int var4, int var5, int var6, int var7, long var8) {
      synchronized (FAILED_QUERIES) {
         NPCPathfinder.FailedQuery var11 = FAILED_QUERIES.get(var0);
         return var11 != null
            && var8 - var11.at < 250000000L
            && var11.sx == var1
            && var11.sy == var2
            && var11.sz == var3
            && var11.tx == var4
            && var11.ty == var5
            && var11.tz == var6
            && var11.maxNodes == var7;
      }
   }

   private static NavPath buildPath(IsoPlayer var0, IsoGridSquare var1, NPCPathfinder.Node var2, boolean var3) {
      List var4 = reconstruct(var2);
      List<NavPath.Waypoint> var5;
      if (var3) {
         var5 = new ArrayList();

         for (int var6 = 1; var6 < var4.size(); var6++) {
            NavPath.Waypoint var7 = (NavPath.Waypoint)var4.get(var6 - 1);
            NavPath.Waypoint var8 = (NavPath.Waypoint)var4.get(var6);
            NavPath.Waypoint var9 = var6 + 1 < var4.size() ? (NavPath.Waypoint)var4.get(var6 + 1) : null;
            if (var9 == null
               || var7.z != var8.z
               || var8.z != var9.z
               || var8.x - var7.x != var9.x - var8.x
               || var8.y - var7.y != var9.y - var8.y
               || NavGrid.requiresInteraction(NavGrid.getSquare((int)var7.x, (int)var7.y, var7.z), NavGrid.getSquare((int)var8.x, (int)var8.y, var8.z))
               || NavGrid.requiresInteraction(NavGrid.getSquare((int)var8.x, (int)var8.y, var8.z), NavGrid.getSquare((int)var9.x, (int)var9.y, var9.z))) {
               var5.add(var8);
            }
         }
      } else {
         var5 = NavPath.adaptiveCheckpoints(var4);
      }

      if (var0 != null && var1 != null && !var5.isEmpty() && NavGrid.levelOf(var0) == var1.getZ()) {
         NavPath.Waypoint var14 = (NavPath.Waypoint)var5.get(0);
         if (var14.z == var1.getZ()
            && !NavPath.canTraverseInteraction(var0, var1, NavGrid.getSquare((int)Math.floor(var14.x), (int)Math.floor(var14.y), var14.z))
            && !NavPath.corridorWalkable(var0.getX(), var0.getY(), var14.x, var14.y, var14.z)) {
            NavPath.Waypoint var15 = centerOf(var1);
            if (!var1.HasStairs() && var14.z == var15.z) {
               float var16 = var14.x - var15.x;
               float var19 = var14.y - var15.y;
               float var10 = var16 * var16 + var19 * var19;
               float var11 = var10 > 0.0F ? ((var0.getX() - var15.x) * var16 + (var0.getY() - var15.y) * var19) / var10 : 0.0F;
               float var12 = var15.x + var16 * var11;
               float var13 = var15.y + var19 * var11;
               if (var11 > 0.0F
                  && var11 < 1.0F
                  && (int)Math.floor(var12) == var1.getX()
                  && (int)Math.floor(var13) == var1.getY()
                  && NavPath.lineWalkable(var0.getX(), var0.getY(), var12, var13, var15.z)
                  && NavPath.corridorWalkable(var12, var13, var14.x, var14.y, var14.z)) {
                  var15 = new NavPath.Waypoint(var12, var13, var15.z);
               }
            }

            boolean var17 = false;
            if (NavPath.lineWalkable(var0.getX(), var0.getY(), var15.x, var15.y, var15.z)) {
               var5.add(0, var15);
               var17 = true;
               return new NavPath((List<NavPath.Waypoint>)var5, true, var17);
            } else {
               return null;
            }
         } else {
            return new NavPath((List<NavPath.Waypoint>)var5, true, false);
         }
      } else {
         return new NavPath((List<NavPath.Waypoint>)var5, true, false);
      }
   }

   private static boolean initialStepReachable(IsoPlayer var0, IsoGridSquare var1, IsoGridSquare var2) {
      if (var0 != null && var1 != null && var2 != null && NavGrid.levelOf(var0) == var1.getZ() && var2.getZ() == var1.getZ()) {
         float var3 = var2.getX() + 0.5F;
         float var4 = var2.getY() + 0.5F;
         if (NavPath.lineWalkable(var0.getX(), var0.getY(), var3, var4, var1.getZ())) {
            return true;
         } else {
            float var5 = var1.getX() + 0.5F;
            float var6 = var1.getY() + 0.5F;
            return NavPath.lineWalkable(var0.getX(), var0.getY(), var5, var6, var1.getZ());
         }
      } else {
         return true;
      }
   }

   private static int heuristic(IsoGridSquare var0, List<IsoGridSquare> var1) {
      int var2 = Integer.MAX_VALUE;

      for (IsoGridSquare var4 : var1) {
         var2 = Math.min(var2, heuristic(var0, var4));
      }

      return var2;
   }

   private static int heuristic(IsoGridSquare var0, IsoGridSquare var1) {
      int var2 = Math.abs(var0.getX() - var1.getX());
      int var3 = Math.abs(var0.getY() - var1.getY());
      int var4 = Math.abs(var0.getZ() - var1.getZ());
      int var5 = 10 * (var2 + var3) + -6 * Math.min(var2, var3);
      return var5 + 10 * var4;
   }

   private static int defaultMaxNodes(int var0, int var1, int var2, int var3, int var4, int var5) {
      int var6 = Math.abs(var0 - var3) + Math.abs(var1 - var4);
      int var7 = Math.abs(var2 - var5);
      int var8 = 1800 + Math.min(2200, var6 * 18) + var7 * 2600;
      return Math.min(9000, var8);
   }

   private static List<NavPath.Waypoint> reconstruct(NPCPathfinder.Node var0) {
      ArrayList var1 = new ArrayList();

      for (NPCPathfinder.Node var2 = var0; var2 != null; var2 = var2.parent) {
         var1.add(0, new NavPath.Waypoint(var2.x + 0.5F, var2.y + 0.5F, var2.z));
      }

      return var1;
   }

   private static NavPath.Waypoint centerOf(IsoGridSquare var0) {
      return new NavPath.Waypoint(var0.getX() + 0.5F, var0.getY() + 0.5F, var0.getZ());
   }

   private static IsoGridSquare nearestWalkable(int var0, int var1, int var2, int var3, int var4) {
      IsoGridSquare var5 = null;
      long var6 = Long.MAX_VALUE;

      for (int var8 = -1; var8 <= 1; var8++) {
         for (int var9 = -1; var9 <= 1; var9++) {
            if (var9 != 0 || var8 != 0) {
               IsoGridSquare var10 = NavGrid.getSquare(var0 + var9, var1 + var8, var2);
               if (NavGrid.isNavigationFloor(var10)) {
                  long var11 = var0 + var9 - var3;
                  long var13 = var1 + var8 - var4;
                  long var15 = var11 * var11 + var13 * var13;
                  if (var15 < var6) {
                     var5 = var10;
                     var6 = var15;
                  }
               }
            }
         }
      }

      return var5;
   }

   private static IsoGridSquare stairGoalAnchor(IsoGridSquare var0, IsoGridSquare var1) {
      IsoGridSquare var2 = NavGrid.stairBottomApproach(var0);
      IsoGridSquare var3 = NavGrid.stairUpperLanding(var0);
      if (var1 != null && var1.getZ() > var0.getZ() && var3 != null) {
         return var3;
      } else {
         return var2 != null ? var2 : var3;
      }
   }

   private static long key(int var0, int var1, int var2) {
      return (var0 & 16777215L) << 40 | (var1 & 16777215L) << 16 | var2 & 65535L;
   }

   private static final class FailedQuery {
      final int sx;
      final int sy;
      final int sz;
      final int tx;
      final int ty;
      final int tz;
      final int maxNodes;
      final long at;

      FailedQuery(int var1, int var2, int var3, int var4, int var5, int var6, int var7, long var8) {
         this.sx = var1;
         this.sy = var2;
         this.sz = var3;
         this.tx = var4;
         this.ty = var5;
         this.tz = var6;
         this.maxNodes = var7;
         this.at = var8;
      }
   }

   private static final class Node {
      final int x;
      final int y;
      final int z;
      int g;
      int f;
      NPCPathfinder.Node parent;
      boolean closed;

      Node(int var1, int var2, int var3, int var4, int var5, NPCPathfinder.Node var6) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.g = var4;
         this.f = var4 + var5;
         this.parent = var6;
      }
   }

   public static final class Search {
      private final IsoPlayer actor;
      private final IsoGridSquare start;
      private final List<IsoGridSquare> goals;
      private final Predicate<IsoGridSquare> destination;
      private final ToIntFunction<IsoGridSquare> penalty;
      private final HashMap<Long, NPCPathfinder.Node> known = new HashMap<>();
      private final HashMap<Long, Integer> costs = new HashMap<>();
      private final PriorityQueue<NPCPathfinder.Node> open;
      private final int limit;
      private int expanded;
      private boolean complete;
      private NavPath path;

      public Search(IsoPlayer var1, Predicate<IsoGridSquare> var2, ToIntFunction<IsoGridSquare> var3, int var4) {
         this(var1, var1.getCurrentSquare(), Collections.emptyList(), var2, var3, var4);
      }

      private Search(IsoPlayer var1, IsoGridSquare var2, List<IsoGridSquare> var3, Predicate<IsoGridSquare> var4, ToIntFunction<IsoGridSquare> var5, int var6) {
         this.actor = var1;
         this.start = var2;
         this.goals = var3;
         this.destination = var4;
         this.penalty = var5;
         this.open = new PriorityQueue<>(
            var4 == null
               ? (var0, var1x) -> Integer.compare(var0.f, var1x.f)
               : Comparator.<NPCPathfinder.Node>comparingInt(var0 -> var0.f)
                  .thenComparingInt(var0 -> var0.g)
                  .thenComparingInt(var0 -> var0.z)
                  .thenComparingInt(var0 -> var0.y)
                  .thenComparingInt(var0 -> var0.x)
         );
         this.limit = Math.max(1, Math.min(9000, var6));
         if (var2 == null) {
            this.complete = true;
         } else {
            NPCPathfinder.Node var7 = new NPCPathfinder.Node(
               var2.getX(), var2.getY(), var2.getZ(), 0, var4 == null ? NPCPathfinder.heuristic(var2, var3) : 0, null
            );
            this.open.add(var7);
            this.known.put(NPCPathfinder.key(var7.x, var7.y, var7.z), var7);
         }
      }

      public boolean complete() {
         return this.complete;
      }

      public int expanded() {
         return this.expanded;
      }

      public NavPath path() {
         return this.path;
      }

      public void advance(int var1) {
         int var2 = 0;

         while (!this.complete && !this.open.isEmpty() && var2++ < var1) {
            NPCPathfinder.Node var3 = this.open.poll();
            if (!var3.closed && this.known.get(NPCPathfinder.key(var3.x, var3.y, var3.z)) == var3) {
               if (++this.expanded > this.limit) {
                  this.complete = true;
                  break;
               }

               var3.closed = true;
               IsoGridSquare var4 = NavGrid.getSquare(var3.x, var3.y, var3.z);
               if (var4 != null) {
                  if (this.destination == null ? this.goals.contains(var4) : var3.parent != null && this.destination.test(var4)) {
                     this.path = NPCPathfinder.buildPath(this.actor, this.start, var3, this.destination != null);
                     this.complete = true;
                     break;
                  }

                  if (var4.HasStairs()) {
                     this.stair(var3, NavGrid.stairBottomApproach(var4));
                     this.stair(var3, NavGrid.stairUpperLanding(var4));
                  } else {
                     for (int var5 = 0; var5 < 8; var5++) {
                        IsoGridSquare var6 = NavGrid.getSquare(var3.x + NPCPathfinder.DX[var5], var3.y + NPCPathfinder.DY[var5], var3.z);
                        if (NavGrid.isNavigationFloor(var6)
                           && NavGrid.canStep(var4, var6)
                           && (var3.parent != null || NPCPathfinder.initialStepReachable(this.actor, var4, var6))) {
                           int var7 = NavGrid.doorEdgeCost(this.actor, var4, var6);
                           int var8 = NavGrid.windowEdgeCost(this.actor, var4, var6);
                           int var9 = NavGrid.fenceEdgeCost(var4, var6);
                           int var10 = NavGrid.garageDoorEdgeCost(this.actor, var4, var6);
                           if (var7 != -1
                              && var8 != -1
                              && var9 != -1
                              && var10 != -1
                              && (
                                 this.destination == null
                                    || NavGrid.requiresInteraction(var4, var6)
                                    || NavPath.corridorWalkable(var3.x + 0.5F, var3.y + 0.5F, var6.getX() + 0.5F, var6.getY() + 0.5F, var3.z)
                              )) {
                              this.offer(var3, var6, (NPCPathfinder.DX[var5] != 0 && NPCPathfinder.DY[var5] != 0 ? 14 : 10) + var7 + var8 + var9 + var10);
                           }
                        }
                     }

                     this.stair(var3, NavGrid.stairLandingAbove(var4));
                     this.stair(var3, NavGrid.stairApproachBelow(var4));
                  }
               }
            }
         }

         if (this.open.isEmpty()) {
            this.complete = true;
         }
      }

      private void stair(NPCPathfinder.Node var1, IsoGridSquare var2) {
         if (var2 != null) {
            this.offer(var1, var2, 50);
         }
      }

      private void offer(NPCPathfinder.Node var1, IsoGridSquare var2, int var3) {
         long var4 = NPCPathfinder.key(var2.getX(), var2.getY(), var2.getZ());
         int var6 = this.penalty == null ? 0 : this.costs.computeIfAbsent(var4, var2x -> this.penalty.applyAsInt(var2));
         if (var6 >= 0) {
            int var7 = var1.g + var3 + Math.min(10000, var6);
            NPCPathfinder.Node var8 = this.known.get(var4);
            if (var8 == null || var8.g > var7) {
               NPCPathfinder.Node var9 = new NPCPathfinder.Node(
                  var2.getX(), var2.getY(), var2.getZ(), var7, this.destination == null ? NPCPathfinder.heuristic(var2, this.goals) : 0, var1
               );
               this.known.put(var4, var9);
               this.open.add(var9);
            }
         }
      }
   }
}
