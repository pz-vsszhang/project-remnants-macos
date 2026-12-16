package npcfw.safehouse.guard;

public final class GuardPatrolNavigator {
   private GuardPatrolNavigator() {
   }

   public static GuardPatrolNavigator.Step next(int var0, int var1, int var2, boolean var3) {
      if (var2 <= 0) {
         throw new IllegalArgumentException("Patrol route is empty");
      } else if (var0 < 0 || var0 >= var2) {
         throw new IllegalArgumentException("Patrol route index is invalid");
      } else if (var2 == 1) {
         return new GuardPatrolNavigator.Step(0, 1);
      } else if (var3) {
         return new GuardPatrolNavigator.Step((var0 + 1) % var2, 1);
      } else {
         int var4 = var1 < 0 ? -1 : 1;
         int var5 = var0 + var4;
         if (var5 < 0 || var5 >= var2) {
            var4 = -var4;
            var5 = var0 + var4;
         }

         return new GuardPatrolNavigator.Step(var5, var4);
      }
   }

   public static final class Step {
      private final int index;
      private final int direction;

      private Step(int var1, int var2) {
         this.index = var1;
         this.direction = var2;
      }

      public int getIndex() {
         return this.index;
      }

      public int getDirection() {
         return this.direction;
      }
   }
}
