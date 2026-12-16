package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import npcfw.core.IsoNPC;
import npcfw.core.NPCTranslation;
import npcfw.safehouse.FactionBase;
import zombie.inventory.InventoryItem;

public final class RecipeCookingService {
   private final CookingGoalRegistry goals;
   private final WaterRequirementResolver waterResolver;
   private final RecipePlanner planner;
   private final RecipeExecutor executor;
   private final RecipeCookingService.ReservationController reservations;
   private final IdentityHashMap<IsoNPC, List<String>> activeReservations = new IdentityHashMap<>();
   private RecipeIndex recipeIndex;

   public RecipeCookingService(RecipeCookingService.ReservationController var1) {
      this(CookingGoalRegistry.getInstance(), new WaterRequirementResolver(), new CookingDiagnostics(), var1);
   }

   RecipeCookingService(CookingGoalRegistry var1, WaterRequirementResolver var2, CookingDiagnostics var3, RecipeCookingService.ReservationController var4) {
      this.goals = var1 != null ? var1 : CookingGoalRegistry.getInstance();
      this.waterResolver = var2 != null ? var2 : new WaterRequirementResolver();
      this.planner = new RecipePlanner(this.goals, this.waterResolver);
      this.executor = new RecipeExecutor(var3);
      this.reservations = var4;
   }

   public CookingContextSnapshot snapshot(IsoNPC var1, FactionBase var2, long var3) {
      return CookingContextSnapshot.capture(var1, var2, this.reservations, var3, this.executor.ownedStationItems(var1));
   }

   public List<RecipeInspection> inspectAll(IsoNPC var1, FactionBase var2, long var3) {
      if (var1 != null && var2 != null) {
         CookingContextSnapshot var5 = this.snapshot(var1, var2, var3);
         return this.planner.inspectAll(var5, this.index(), this.projection(var5, Collections.emptyList()));
      } else {
         return Collections.emptyList();
      }
   }

   public List<RecipeInspection> inspectAll(CookingContextSnapshot var1) {
      return this.inspectAll(var1, Collections.emptyList());
   }

   public List<RecipeInspection> inspectAll(CookingContextSnapshot var1, List<String> var2) {
      return var1 == null ? Collections.emptyList() : this.planner.inspectAll(var1, this.index(), this.projection(var1, var2));
   }

   public RecipeInspection inspect(IsoNPC var1, FactionBase var2, String var3, long var4) {
      return this.inspect(var1, var2, var3, var4, Collections.emptyList());
   }

   public RecipeInspection inspect(IsoNPC var1, FactionBase var2, String var3, long var4, List<String> var6) {
      if (var1 != null && var2 != null && !clean(var3).isEmpty()) {
         CookingContextSnapshot var7 = this.snapshot(var1, var2, var4);
         return this.planner.inspect(var7, this.index(), var3, this.projection(var7, var6));
      } else {
         return null;
      }
   }

   public int capacity(IsoNPC var1, FactionBase var2, String var3, long var4) {
      return this.capacity(var1, var2, var3, var4, Collections.emptyList());
   }

   public int capacity(IsoNPC var1, FactionBase var2, String var3, long var4, List<String> var6) {
      RecipeInspection var7 = this.inspect(var1, var2, var3, var4, var6);
      return var7 != null ? var7.capacity : 0;
   }

   public RecipeCookingService.StartResult start(IsoNPC var1, FactionBase var2, String var3, long var4) {
      return this.start(var1, var2, var3, var4, false);
   }

   public RecipeCookingService.StartResult start(IsoNPC var1, FactionBase var2, String var3, long var4, boolean var6) {
      if (var1 == null || var2 == null) {
         return new RecipeCookingService.StartResult(
            false, NPCTranslation.text("IGUI_NPCFW_Cooking_CookOrSafehouseUnavailable", "Cook or safehouse unavailable."), null
         );
      } else if (this.executor.hasActiveJob(var1)) {
         return new RecipeCookingService.StartResult(
            false, NPCTranslation.text("IGUI_NPCFW_Cooking_CookAlreadyBusy", "Cook already has an active recipe job."), null
         );
      } else {
         CookingContextSnapshot var7 = this.snapshot(var1, var2, var4);
         RecipeInspection var8 = this.planner.inspect(var7, this.index(), var3);
         if (var8 == null) {
            return new RecipeCookingService.StartResult(false, NPCTranslation.text("IGUI_NPCFW_Cooking_RecipeNotFound", "Recipe not found."), null);
         } else if (var8.enabled && var8.plan != null) {
            return this.startPlan(var1, var8, var4, var6);
         } else {
            String var9 = !var8.blockedReason.isEmpty() ? var8.blockedReason : var8.statusLabel;
            return new RecipeCookingService.StartResult(false, var9, var8);
         }
      }
   }

   public RecipeCookingService.StartResult startBest(IsoNPC var1, FactionBase var2, long var3) {
      if (var1 == null || var2 == null) {
         return new RecipeCookingService.StartResult(
            false, NPCTranslation.text("IGUI_NPCFW_Cooking_CookOrSafehouseUnavailable", "Cook or safehouse unavailable."), null
         );
      } else if (this.executor.hasActiveJob(var1)) {
         return new RecipeCookingService.StartResult(
            false, NPCTranslation.text("IGUI_NPCFW_Cooking_CookAlreadyBusy", "Cook already has an active recipe job."), null
         );
      } else {
         CookingContextSnapshot var5 = this.snapshot(var1, var2, var3);
         RecipeIndex var6 = this.index();
         RecipePlan var7 = this.planner.planBest(var5, var6);
         if (var7 == null) {
            return new RecipeCookingService.StartResult(
               false, NPCTranslation.text("IGUI_NPCFW_Cooking_NoCompleteRecipe", "No complete recipe is currently available."), null
            );
         } else {
            RecipeInspection var8 = this.planner.inspect(var5, var6, var7.requestedRecipeId);
            return var8 != null && var8.plan != null
               ? this.startPlan(var1, var8, var3, false)
               : new RecipeCookingService.StartResult(
                  false, NPCTranslation.text("IGUI_NPCFW_Cooking_InputsChanged", "Recipe inputs changed while planning."), var8
               );
         }
      }
   }

   public RecipeCookingService.Event tick(IsoNPC var1, long var2) {
      if (var1 != null && this.executor.hasActiveJob(var1)) {
         RecipeCookingService.Event var4 = this.maintainReservations(var1, var2);
         if (var4.terminal()) {
            return var4;
         } else {
            RecipeExecutor.Event var5 = this.executor.tick(var1);
            RecipeCookingService.Event var6 = convert(var5);
            if (var6.terminal()) {
               this.release(var1);
            }

            return var6;
         }
      } else {
         return idle();
      }
   }

   public RecipeCookingService.Event maintainReservations(IsoNPC var1, long var2) {
      if (var1 != null && this.executor.hasActiveJob(var1)) {
         List var4 = this.activeReservations.get(var1);
         if (this.reservations != null && var4 != null && !var4.isEmpty() && !this.reservations.reserve(var1, var4, var2)) {
            RecipeExecutor.Event var5 = this.executor
               .cancel(var1, NPCTranslation.text("IGUI_NPCFW_Cooking_ReservationTaken", "Recipe input reservation was acquired by another cook."));
            this.activeReservations.remove(var1);
            return convert(var5);
         } else {
            return idle();
         }
      } else {
         return idle();
      }
   }

   public void interrupt(IsoNPC var1, String var2) {
      this.executor.interrupt(var1, var2);
   }

   public RecipeCookingService.Event cancel(IsoNPC var1, String var2) {
      RecipeExecutor.Event var3 = this.executor.cancel(var1, var2);
      this.release(var1);
      return convert(var3);
   }

   public boolean hasActiveJob(IsoNPC var1) {
      return this.executor.hasActiveJob(var1);
   }

   public String activeRequestId(IsoNPC var1) {
      return this.executor.activeRequestId(var1);
   }

   public String activeState(IsoNPC var1) {
      return this.executor.activeState(var1);
   }

   public synchronized void refreshRecipeIndex() {
      this.recipeIndex = RecipeIndex.load();
   }

   public synchronized void reset() {
      for (IsoNPC var2 : new ArrayList<>(this.activeReservations.keySet())) {
         this.cancel(var2, NPCTranslation.text("IGUI_NPCFW_Cooking_SessionReset", "Framework session reset."));
      }

      this.activeReservations.clear();
      this.recipeIndex = null;
   }

   private RecipeCookingService.StartResult startPlan(IsoNPC var1, RecipeInspection var2, long var3, boolean var5) {
      RecipePlan var6 = var2.plan;
      List var7 = var6.reservationKeys;
      if (this.reservations != null && !var7.isEmpty() && !this.reservations.reserve(var1, var7, var3)) {
         return new RecipeCookingService.StartResult(
            false, NPCTranslation.text("IGUI_NPCFW_Cooking_InputsReserved", "Selected recipe inputs are reserved by another NPC."), var2
         );
      } else if (!this.executor.start(var1, var6, var5)) {
         if (this.reservations != null && !var7.isEmpty()) {
            this.reservations.release(var1, var7);
         }

         return new RecipeCookingService.StartResult(
            false, NPCTranslation.text("IGUI_NPCFW_Cooking_CouldNotStartRecipe", "Could not start recipe execution."), var2
         );
      } else {
         this.activeReservations.put(var1, var7);
         return new RecipeCookingService.StartResult(true, "", var2);
      }
   }

   private synchronized RecipeIndex index() {
      if (this.recipeIndex == null || this.recipeIndex.all().isEmpty()) {
         this.recipeIndex = RecipeIndex.load();
      }

      return this.recipeIndex;
   }

   private RecipePlanner.Allocation projection(CookingContextSnapshot var1, List<String> var2) {
      RecipePlanner.Allocation var3 = this.planner.newAllocation();
      if (var1 == null) {
         return var3;
      } else {
         this.planner.commitActiveJob(var1, this.executor.job(var1.npc), var3);
         if (var2 != null) {
            RecipeIndex var4 = this.index();

            for (String var6 : var2) {
               if (!clean(var6).isEmpty()) {
                  this.planner.commitRecipe(var1, var4, var6, var3);
               }
            }
         }

         return var3;
      }
   }

   private void release(IsoNPC var1) {
      List var2 = this.activeReservations.remove(var1);
      if (this.reservations != null && var2 != null && !var2.isEmpty()) {
         this.reservations.release(var1, var2);
      }
   }

   private static RecipeCookingService.Event convert(RecipeExecutor.Event var0) {
      if (var0 == null) {
         return idle();
      } else {
         RecipeCookingService.Outcome var1;
         switch (var0.outcome) {
            case RUNNING:
               var1 = RecipeCookingService.Outcome.RUNNING;
               break;
            case COMPLETED:
               var1 = RecipeCookingService.Outcome.COMPLETED;
               break;
            case FAILED:
               var1 = RecipeCookingService.Outcome.FAILED;
               break;
            case CANCELED:
               var1 = RecipeCookingService.Outcome.CANCELED;
               break;
            default:
               var1 = RecipeCookingService.Outcome.IDLE;
         }

         return new RecipeCookingService.Event(var1, var0.jobId, var0.requestId, var0.reason, var0.outputs);
      }
   }

   private static RecipeCookingService.Event idle() {
      return new RecipeCookingService.Event(RecipeCookingService.Outcome.IDLE, "", "", "", Collections.emptyList());
   }

   private static String clean(String var0) {
      return var0 != null ? var0.trim() : "";
   }

   public static final class Event {
      public final RecipeCookingService.Outcome outcome;
      public final String jobId;
      public final String requestId;
      public final String reason;
      public final List<InventoryItem> outputs;

      private Event(RecipeCookingService.Outcome var1, String var2, String var3, String var4, List<InventoryItem> var5) {
         this.outcome = var1 != null ? var1 : RecipeCookingService.Outcome.IDLE;
         this.jobId = RecipeCookingService.clean(var2);
         this.requestId = RecipeCookingService.clean(var3);
         this.reason = RecipeCookingService.clean(var4);
         this.outputs = var5 != null ? Collections.unmodifiableList(new ArrayList<>(var5)) : Collections.emptyList();
      }

      public boolean terminal() {
         return this.outcome == RecipeCookingService.Outcome.COMPLETED
            || this.outcome == RecipeCookingService.Outcome.FAILED
            || this.outcome == RecipeCookingService.Outcome.CANCELED;
      }
   }

   public static enum Outcome {
      IDLE,
      RUNNING,
      COMPLETED,
      FAILED,
      CANCELED;
   }

   public interface ReservationController extends CookingContextSnapshot.ReservationView {
      boolean reserve(IsoNPC var1, List<String> var2, long var3);

      void renew(IsoNPC var1, List<String> var2, long var3);

      void release(IsoNPC var1, List<String> var2);
   }

   public static final class StartResult {
      public final boolean started;
      public final String reason;
      public final RecipeInspection inspection;

      private StartResult(boolean var1, String var2, RecipeInspection var3) {
         this.started = var1;
         this.reason = RecipeCookingService.clean(var2);
         this.inspection = var3;
      }
   }
}
