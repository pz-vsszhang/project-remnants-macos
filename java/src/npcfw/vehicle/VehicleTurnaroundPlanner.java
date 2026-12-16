package npcfw.vehicle;

final class VehicleTurnaroundPlanner {
   private static final float PREFERRED_SIDE_TOLERANCE = 0.85F;
   static final float FORWARD_STEERING_FRACTION = 0.85F;
   static final float REVERSE_STEERING_FRACTION = 0.78F;
   private static final float TIGHT_RADIUS_FACTOR = 0.65F;

   private VehicleTurnaroundPlanner() {
   }

   static float turnRadius(VehicleAccess.VehicleGeometry var0) {
      return turnRadius(var0, 0.85F);
   }

   static float turnRadius(VehicleAccess.VehicleGeometry var0, float var1) {
      VehicleAccess.VehicleGeometry var2 = var0 != null ? var0 : VehicleAccess.getVehicleGeometry(null);
      float var3 = clamp(var2.maxSteeringAngle * clamp(var1, 0.1F, 1.0F), 0.16F, 0.52F);
      return clamp(var2.wheelbase / Math.max(0.08F, (float)Math.tan(var3)), 2.4F, 12.0F);
   }

   static float stoppingClearance(float var0) {
      float var1 = Math.max(0.0F, var0) / 3.6F;
      return clamp(0.42F + var1 * 0.14F + var1 * var1 / 8.4F, 0.85F, 2.45F);
   }

   static float tightTurnRadius(VehicleAccess.VehicleGeometry var0, float var1) {
      return clamp(turnRadius(var0, var1) * 0.65F, 2.4F, 12.0F);
   }

   static VehicleTurnaroundPlanner.Decision choose(float var0, float var1, float var2, float var3, float var4, float var5, int var6) {
      return choose(
         var0, var1, var2, var3, var4, var5, var6, blockerLabel(var0, var4), blockerLabel(var1, var4), blockerLabel(var2, var5), blockerLabel(var3, var5)
      );
   }

   static VehicleTurnaroundPlanner.Decision choose(
      float var0, float var1, float var2, float var3, float var4, float var5, int var6, String var7, String var8, String var9, String var10
   ) {
      int var11 = normalizeSide(var6);
      int var12 = chooseSide(var0, var1, var4, var11);
      int var13 = chooseSide(var2, var3, var5, -var11);
      return new VehicleTurnaroundPlanner.Decision(
         var12, var13, var0, var1, var2, var3, var4, var5, var11, var7, var8, var9, var10, true, decisionReason(var12, var13)
      );
   }

   private static String blockerLabel(float var0, float var1) {
      return var0 >= Math.max(0.0F, var1) ? "clear" : "unspecified";
   }

   private static String decisionReason(int var0, int var1) {
      if (var0 != 0) {
         return "forward_arc_clear";
      } else {
         return var1 != 0 ? "forward_blocked_reverse_arc_clear" : "boxed_no_clear_arc";
      }
   }

   private static int chooseSide(float var0, float var1, float var2, int var3) {
      float var4 = Math.max(0.0F, var2);
      boolean var5 = var0 >= var4;
      boolean var6 = var1 >= var4;
      if (!var5 && !var6) {
         return 0;
      } else if (var5 && !var6) {
         return -1;
      } else if (var6 && !var5) {
         return 1;
      } else if (var3 < 0 && var0 + 0.85F >= var1) {
         return -1;
      } else if (var3 > 0 && var1 + 0.85F >= var0) {
         return 1;
      } else {
         return var0 >= var1 ? -1 : 1;
      }
   }

   private static int normalizeSide(int var0) {
      return var0 < 0 ? -1 : (var0 > 0 ? 1 : 0);
   }

   private static float clamp(float var0, float var1, float var2) {
      return Math.max(var1, Math.min(var2, var0));
   }

   static final class Decision {
      final int forwardSide;
      final int reverseSide;
      final float forwardClearance;
      final float reverseClearance;
      final float forwardLeftClearance;
      final float forwardRightClearance;
      final float reverseLeftClearance;
      final float reverseRightClearance;
      final float minimumForwardClearance;
      final float minimumReverseClearance;
      final int preferredForwardSide;
      final String forwardLeftBlocker;
      final String forwardRightBlocker;
      final String reverseLeftBlocker;
      final String reverseRightBlocker;
      final boolean measured;
      final String reason;

      Decision(
         int var1,
         int var2,
         float var3,
         float var4,
         float var5,
         float var6,
         float var7,
         float var8,
         int var9,
         String var10,
         String var11,
         String var12,
         String var13,
         boolean var14,
         String var15
      ) {
         this.forwardSide = VehicleTurnaroundPlanner.normalizeSide(var1);
         this.reverseSide = VehicleTurnaroundPlanner.normalizeSide(var2);
         this.forwardLeftClearance = Math.max(0.0F, var3);
         this.forwardRightClearance = Math.max(0.0F, var4);
         this.reverseLeftClearance = Math.max(0.0F, var5);
         this.reverseRightClearance = Math.max(0.0F, var6);
         this.forwardClearance = Math.max(this.forwardLeftClearance, this.forwardRightClearance);
         this.reverseClearance = Math.max(this.reverseLeftClearance, this.reverseRightClearance);
         this.minimumForwardClearance = Math.max(0.0F, var7);
         this.minimumReverseClearance = Math.max(0.0F, var8);
         this.preferredForwardSide = VehicleTurnaroundPlanner.normalizeSide(var9);
         this.forwardLeftBlocker = safeLabel(var10);
         this.forwardRightBlocker = safeLabel(var11);
         this.reverseLeftBlocker = safeLabel(var12);
         this.reverseRightBlocker = safeLabel(var13);
         this.measured = var14;
         this.reason = safeLabel(var15);
      }

      private static String safeLabel(String var0) {
         return var0 != null && !var0.isEmpty() ? var0 : "unknown";
      }

      static VehicleTurnaroundPlanner.Decision blocked() {
         return unavailable("not_evaluated");
      }

      static VehicleTurnaroundPlanner.Decision unavailable(String var0) {
         return new VehicleTurnaroundPlanner.Decision(
            0, 0, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0, "not_measured", "not_measured", "not_measured", "not_measured", false, var0
         );
      }
   }
}
