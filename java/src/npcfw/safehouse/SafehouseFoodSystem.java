package npcfw.safehouse;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.Map.Entry;
import npcfw.conversation.LLMActionProposal;
import npcfw.core.GibberishBridge;
import npcfw.core.IsoNPC;
import npcfw.core.NPCManager;
import npcfw.core.NPCTranslation;
import npcfw.core.SelfCareCoordinator;
import npcfw.data.NPCData;
import npcfw.data.NPCDirectOrderState;
import npcfw.inventory.NPCContainerAccess;
import npcfw.nav.NavGrid;
import npcfw.safehouse.cooking.CookingContextSnapshot;
import npcfw.safehouse.cooking.CookingStationSafety;
import npcfw.safehouse.cooking.RecipeCookingService;
import npcfw.safehouse.cooking.RecipeInspection;
import npcfw.safehouse.cooking.RecipePlan;
import npcfw.safehouse.leisure.SafehouseLeisureSystem;
import npcfw.tasks.NPCItemTransferExecutor;
import npcfw.tasks.NPCMoveTargets;
import npcfw.tasks.NPCTask;
import zombie.characters.CharacterStat;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.Stats;
import zombie.debug.DebugLog;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.inventory.ItemContainer;
import zombie.inventory.types.Food;
import zombie.inventory.types.InventoryContainer;
import zombie.inventory.types.Literature;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoStove;
import zombie.scripting.objects.ItemTag;

public final class SafehouseFoodSystem {
   private static final String BB_PLAN = "safehouse.food.plan";
   private static final String BB_COOK_PLAN = "safehouse.food.cookPlan";
   private static final String BB_MEAL_SEARCH_PLAN = "safehouse.food.mealSearchPlan";
   private static final String BB_MEAL_DELIVERY_PLAN = "safehouse.food.mealDeliveryPlan";
   private static final String BB_COOK_STATUS_CHECK = "safehouse.food.cookStatusCheck";
   private static final String DIRECT_COOK_PREFIX = "COOK_ITEM:";
   private static final String BB_COOLDOWN = "safehouse.food.cooldown";
   private static final String TASK_SOURCE = "SafehouseFood";
   private static final String RETURN_TASK_SOURCE = "SafehouseFoodReturn";
   private static final String DIRECT_RECIPE_MARKER = "npcfwDirectCookRecipe";
   private static final String USED_RETURN_MARKER = "npcfwUsedItemReturn";
   private static final String SHARED_MEAL_MARKER = "npcfwSharedMeal";
   private static final String BB_USED_RETURN_SCAN = "safehouse.food.usedReturnScan";
   private static final float HUNGER_THRESHOLD = 0.15F;
   private static final float EMERGENCY_HUNGER_THRESHOLD = 0.45F;
   private static final float EXTREME_HUNGER_THRESHOLD = 0.75F;
   private static final float SCAN_COOLDOWN_SEC = 3.0F;
   private static final float STRICT_INTERACTION_DIST_SQ = 0.42249995F;
   private static final float MEAL_CONTACT_DIST_SQ = 2.7224998F;
   private static final float MEAL_TARGET_REPATH_DIST_SQ = 6.25F;
   private static final int MAX_INVENTORY_DEPTH = 6;
   private static final int MAX_MOVE_ATTEMPTS = 2;
   private static final int MAX_TRANSFER_ATTEMPTS = 2;
   private static final int MAX_COOK_BATCH_ITEMS = 5;
   private static final int COOK_BATCH_BUFFER = 1;
   private static final long MAX_COOK_STATION_STALL_MS = 45000L;
   private static final float HOT_MEAL_HEAT = 1.3F;
   private static final long REQUEST_TTL_MS = 90000L;
   private static final long MEAL_RETRY_INITIAL_MS = 30000L;
   private static final long MEAL_RETRY_MAX_MS = 120000L;
   private static final long MEAL_REVISION_DEBOUNCE_MS = 10000L;
   private static final long KITCHEN_PROBE_INTERVAL_MS = 5000L;
   private static final long MANUAL_REQUEST_RETRY_MS = 2500L;
   private static final long RESERVATION_TTL_MS = 25000L;
   private static final long HOUSEKEEPING_INTERVAL_MS = 5000L;
   private static final long RETURN_DESTINATION_RETRY_MS = 10000L;
   private static final int MAX_MANUAL_COOK_QUEUE_UNITS = 24;
   private static final int MAX_REQUEST_QUANTITY = 20;
   private static final HashMap<String, SafehouseFoodSystem.MealRequest> REQUESTS = new HashMap<>();
   private static final HashMap<String, ArrayList<SafehouseFoodSystem.CookRequest>> COOK_REQUESTS = new HashMap<>();
   private static final HashMap<String, SafehouseFoodSystem.ActiveCookRequest> ACTIVE_COOK_REQUESTS = new HashMap<>();
   private static final HashMap<String, SafehouseFoodSystem.CookingReturnSession> COOK_RETURN_SESSIONS = new HashMap<>();
   private static final HashMap<String, SafehouseFoodSystem.DirectDeliveryResult> DIRECT_DELIVERY_RESULTS = new HashMap<>();
   private static final HashMap<String, SafehouseFoodSystem.Reservation> RESERVATIONS = new HashMap<>();
   private static final RecipeCookingService RECIPE_COOKING = new RecipeCookingService(new RecipeCookingService.ReservationController() {
      @Override
      public boolean isReservedByOther(IsoNPC var1, String var2, long var3) {
         return SafehouseFoodSystem.isReservedByOther(var1, var2, var3);
      }

      @Override
      public boolean reserve(IsoNPC var1, List<String> var2, long var3) {
         String var5 = SafehouseFoodSystem.ownerKey(var1);

         for (String var7 : var2) {
            SafehouseFoodSystem.Reservation var8 = SafehouseFoodSystem.RESERVATIONS.get(var7);
            if (var8 != null && var8.expiresAtMs > var3 && !var5.equals(var8.ownerKey)) {
               return false;
            }
         }

         for (String var10 : var2) {
            SafehouseFoodSystem.RESERVATIONS.put(var10, new SafehouseFoodSystem.Reservation(var5, var3 + 25000L));
         }

         return true;
      }

      @Override
      public void renew(IsoNPC var1, List<String> var2, long var3) {
         String var5 = SafehouseFoodSystem.ownerKey(var1);

         for (String var7 : var2) {
            SafehouseFoodSystem.Reservation var8 = SafehouseFoodSystem.RESERVATIONS.get(var7);
            if (var8 == null || var5.equals(var8.ownerKey)) {
               SafehouseFoodSystem.RESERVATIONS.put(var7, new SafehouseFoodSystem.Reservation(var5, var3 + 25000L));
            }
         }
      }

      @Override
      public void release(IsoNPC var1, List<String> var2) {
         String var3 = SafehouseFoodSystem.ownerKey(var1);

         for (String var5 : var2) {
            SafehouseFoodSystem.Reservation var6 = SafehouseFoodSystem.RESERVATIONS.get(var5);
            if (var6 == null || var3.equals(var6.ownerKey)) {
               SafehouseFoodSystem.RESERVATIONS.remove(var5);
            }
         }
      }
   });
   private static long lastHousekeepingMs;
   private static long nextMealOrderId;
   private static long mealAvailabilityRevision = 1L;
   private static final WeakHashMap<FactionBase, SafehouseFoodSystem.KitchenProbe> KITCHENS = new WeakHashMap<>();

   private SafehouseFoodSystem() {
   }

   static RecipeCookingService recipeCookingService() {
      return RECIPE_COOKING;
   }

   public static synchronized void reset() {
      RECIPE_COOKING.reset();
      CookingStationSafety.reset();
      REQUESTS.clear();
      COOK_REQUESTS.clear();
      ACTIVE_COOK_REQUESTS.clear();
      COOK_RETURN_SESSIONS.clear();
      DIRECT_DELIVERY_RESULTS.clear();
      RESERVATIONS.clear();
      lastHousekeepingMs = 0L;
      nextMealOrderId = 0L;
      mealAvailabilityRevision = 1L;
      KITCHENS.clear();
   }

   public static void release(IsoNPC var0, String var1) {
      if (var0 != null) {
         String var2 = ownerKey(var0);
         String var3 = safeText(var1, "cook released");
         if (RECIPE_COOKING.hasActiveJob(var0)) {
            RECIPE_COOKING.cancel(var0, var3);
         }

         SafehouseFoodSystem.MealDeliveryPlan var4 = currentMealDelivery(var0);
         if (var4 != null) {
            releaseDeliveryReservation(var0, var4);
            cancelMealTicket(var4.orderId, var3);
         }

         SafehouseFoodSystem.MealRequest var5 = REQUESTS.get(var2);
         if (var5 != null) {
            cancelMealTicket(var5.requestId, var3);
         }

         Object var6 = var0.getBlackboard() != null ? var0.getBlackboard().get("safehouse.food.cookPlan") : null;
         if (var6 instanceof SafehouseFoodSystem.CookPlan) {
            turnOffStationIfOwned((SafehouseFoodSystem.CookPlan)var6);
            CookingStationSafety.release(var0);
            releaseReservation(var0, (SafehouseFoodSystem.CookPlan)var6);
         }

         Object var7 = var0.getBlackboard() != null ? var0.getBlackboard().get("safehouse.food.plan") : null;
         if (var7 instanceof SafehouseFoodSystem.FoodPlan) {
            releaseReservation(var0, (SafehouseFoodSystem.FoodPlan)var7);
         }

         if (var0.getBlackboard() != null) {
            var0.getBlackboard().remove("safehouse.food.plan");
            var0.getBlackboard().remove("safehouse.food.cookPlan");
            var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
            var0.getBlackboard().remove("safehouse.food.mealDeliveryPlan");
         }

         SafehouseFoodSystem.ActiveCookRequest var8 = ACTIVE_COOK_REQUESTS.remove(var2);
         if (var8 != null && var8.isNpcMealRequest()) {
            cancelMealTicket(var8.orderId, var3);
         }

         COOK_REQUESTS.remove(var2);
         COOK_RETURN_SESSIONS.remove(var2);
         DIRECT_DELIVERY_RESULTS.remove(var2);
         releaseOwnedReservations(var2);
         setFoodIdle(var0);
      }
   }

   private static void releaseOwnedReservations(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         Iterator var1 = RESERVATIONS.entrySet().iterator();

         while (var1.hasNext()) {
            SafehouseFoodSystem.Reservation var2 = (SafehouseFoodSystem.Reservation)((Entry)var1.next()).getValue();
            if (var2 != null && var0.equals(var2.ownerKey)) {
               var1.remove();
            }
         }
      }
   }

   public static boolean hasActiveRuntimeWork(IsoNPC var0) {
      if (var0 == null) {
         return false;
      } else {
         SafehouseFoodSystem.CookingReturnSession var1 = COOK_RETURN_SESSIONS.get(ownerKey(var0));
         return RECIPE_COOKING.hasActiveJob(var0)
            || currentPlan(var0) != null
            || currentCookPlan(var0) != null
            || currentMealSearch(var0) != null
            || currentMealDelivery(var0) != null
            || var1 != null && var1.returning;
      }
   }

   static List<RecipeInspection> inspectRecipeOptions(CookingContextSnapshot var0) {
      return var0 == null ? Collections.emptyList() : RECIPE_COOKING.inspectAll(var0, queuedRecipeIds(var0.npc, var0.capturedAtMs));
   }

   static SafehouseFoodSystem.CookRequestAvailability checkCookRequestAvailability(IsoNPC var0, String var1) {
      return checkCookRequestAvailability(var0, var1, true);
   }

   private static SafehouseFoodSystem.CookRequestAvailability checkCookRequestAvailabilityNow(IsoNPC var0, String var1) {
      return checkCookRequestAvailability(var0, var1, false);
   }

   private static SafehouseFoodSystem.CookRequestAvailability checkCookRequestAvailability(IsoNPC var0, String var1, boolean var2) {
      if (var0 == null || var0.getNPCData() == null || var1 == null || var1.trim().isEmpty()) {
         return SafehouseFoodSystem.CookRequestAvailability.unavailable(NPCTranslation.text("IGUI_NPCFW_Cooking_CookNpcUnavailable", "Cook NPC unavailable."));
      } else if (!NPCManager.isBaseResident(var0.getNPCData())) {
         return SafehouseFoodSystem.CookRequestAvailability.unavailable(
            NPCTranslation.text("IGUI_NPCFW_Cooking_CookNotSafehouseResident", "Cook is not assigned to the safehouse.")
         );
      } else if (SafehouseJob.fromString(var0.getNPCData().safehouseJob) != SafehouseJob.COOK) {
         return SafehouseFoodSystem.CookRequestAvailability.unavailable(NPCTranslation.text("IGUI_NPCFW_Cooking_NpcNotCook", "NPC is not assigned as cook."));
      } else if (!var0.isDead() && !var0.isAsleep() && var0.getVehicle() == null) {
         FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var3 == null) {
            return SafehouseFoodSystem.CookRequestAvailability.unavailable(NPCTranslation.text("IGUI_NPCFW_Cooking_ClaimSafehouse", "Claim a safehouse first."));
         } else {
            long var4 = System.currentTimeMillis();
            housekeep(var4);
            String var6 = var1.trim();
            if (var6.startsWith("COOK_ITEM:")) {
               SafehouseFoodSystem.CookPlan var10 = findCookPlanByItemType(var0, var3, var6.substring("COOK_ITEM:".length()), var4);
               return var10 != null
                  ? SafehouseFoodSystem.CookRequestAvailability.available()
                  : SafehouseFoodSystem.CookRequestAvailability.unavailable(describeCookRequestFailure(var0, var3, var6, var4));
            } else {
               List var7 = var2 ? queuedRecipeIds(var0, var4) : Collections.emptyList();
               RecipeInspection var8 = RECIPE_COOKING.inspect(var0, var3, var6, var4, var7);
               if (var8 != null && var8.enabled && var8.plan != null) {
                  return SafehouseFoodSystem.CookRequestAvailability.available();
               } else {
                  String var9 = var8 != null
                     ? safeText(var8.blockedReason, var8.statusLabel)
                     : NPCTranslation.text("IGUI_NPCFW_Cooking_RecipeNotFound", "Recipe not found.");
                  return SafehouseFoodSystem.CookRequestAvailability.unavailable(var9);
               }
            }
         }
      } else {
         return SafehouseFoodSystem.CookRequestAvailability.unavailable(NPCTranslation.text("IGUI_NPCFW_Cooking_CookUnavailable", "Cook is unavailable."));
      }
   }

   public static int maxRequestQuantity(IsoNPC var0, String var1) {
      if (var0 != null && var1 != null && !var1.trim().isEmpty()) {
         FactionBase var2 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var2 == null) {
            return 0;
         } else {
            long var3 = System.currentTimeMillis();
            housekeep(var3);
            String var5 = var1.trim();
            int var6;
            if (var5.startsWith("COOK_ITEM:")) {
               var6 = directCookItemCount(var0, var2, var5.substring("COOK_ITEM:".length()), var3);
            } else {
               var6 = RECIPE_COOKING.capacity(var0, var2, var5, var3, queuedRecipeIds(var0, var3));
               if (var6 <= 0) {
                  return 0;
               }
            }

            int var7 = var6;
            if (var5.startsWith("COOK_ITEM:")) {
               int var8 = queuedUnitsForRequest(var0, var5, var3) + activeUnconsumedRequestUnits(var0, var5);
               var7 = Math.max(0, var6 - var8);
            }

            int var10 = !hasActiveFoodWork(var0) && !hasQueuedCookRequest(var0, var3) ? 1 : 0;
            int var9 = availableQueueUnits(var0, var3) + var10;
            return Math.max(0, Math.min(20, Math.min(var7, var9)));
         }
      } else {
         return 0;
      }
   }

   private static int directCookItemCount(IsoNPC var0, FactionBase var1, String var2, long var3) {
      if (var1 != null && var2 != null && !var2.trim().isEmpty()) {
         String var5 = safeLower(var2.trim());
         int var6 = 0;

         for (FactionBase.StorageAssignment var8 : var1.storageAssignments) {
            if (isFoodStorage(var8)) {
               ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var8);
               if (var9 != null && var9.getItems() != null) {
                  for (InventoryItem var11 : containerTreeItems(var9)) {
                     if (var11 instanceof Food && var11.getContainer() != null) {
                        Food var12 = (Food)var11;
                        if (var5.equals(safeLower(var12.getFullType()))
                           && needsCookingWork(classifyFood(var12))
                           && !isReservedByOther(var0, foodItemKey(var8, var12), var3)) {
                           var6++;
                        }
                     }
                  }
               }
            }
         }

         return var6;
      } else {
         return 0;
      }
   }

   private static int queuedUnitsForRequest(IsoNPC var0, String var1, long var2) {
      if (var0 != null && var1 != null) {
         ArrayList<SafehouseFoodSystem.CookRequest> var4 = COOK_REQUESTS.get(ownerKey(var0));
         if (var4 == null) {
            return 0;
         } else {
            pruneCookQueue(var4, var2);
            int var5 = 0;

            for (SafehouseFoodSystem.CookRequest var7 : var4) {
               if (var7 != null && var1.equals(var7.recipeId)) {
                  var5 += Math.max(0, var7.quantity);
               }
            }

            return var5;
         }
      } else {
         return 0;
      }
   }

   private static List<String> queuedRecipeIds(IsoNPC var0, long var1) {
      if (var0 == null) {
         return Collections.emptyList();
      } else {
         ArrayList<SafehouseFoodSystem.CookRequest> var3 = COOK_REQUESTS.get(ownerKey(var0));
         if (var3 != null && !var3.isEmpty()) {
            pruneCookQueue(var3, var1);
            ArrayList var4 = new ArrayList();

            for (SafehouseFoodSystem.CookRequest var6 : var3) {
               if (var6 != null && var6.recipeId != null && !var6.recipeId.startsWith("COOK_ITEM:")) {
                  for (int var7 = 0; var7 < Math.max(0, var6.quantity); var7++) {
                     var4.add(var6.recipeId);
                  }
               }
            }

            return var4;
         } else {
            return Collections.emptyList();
         }
      }
   }

   private static int activeUnconsumedRequestUnits(IsoNPC var0, String var1) {
      SafehouseFoodSystem.ActiveCookRequest var2 = ACTIVE_COOK_REQUESTS.get(ownerKey(var0));
      if (var2 != null && var1.equals(var2.recipeId)) {
         SafehouseFoodSystem.CookPlan var3 = currentCookPlan(var0);
         if (var3 != null && var1.equals(var3.requestedRecipeId)) {
            ItemContainer var4 = SafehouseStorageAccess.resolveStorage(var3.sourceStorage);

            for (SafehouseFoodSystem.CookEntry var6 : var3.entries) {
               if (var6 != null && var6.food != null && var6.food.getContainer() == var4) {
                  return 1;
               }
            }

            return 0;
         } else {
            return 1;
         }
      } else {
         return 0;
      }
   }

   public static boolean requestRecipe(IsoNPC var0, String var1) {
      return requestRecipe(var0, var1, 1);
   }

   public static boolean requestRecipe(IsoNPC var0, String var1, int var2) {
      return requestRecipe(var0, var1, var2, null);
   }

   public static boolean requestRecipe(IsoNPC var0, String var1, int var2, IsoPlayer var3) {
      if (var0 == null || var0.getNPCData() == null || var1 == null || var1.trim().isEmpty()) {
         return false;
      } else if (!NPCManager.isBaseResident(var0.getNPCData())) {
         return false;
      } else if (SafehouseJob.fromString(var0.getNPCData().safehouseJob) != SafehouseJob.COOK) {
         return false;
      } else if (var0.isDead() || var0.isAsleep() || var0.getVehicle() != null) {
         return false;
      } else if (var2 >= 1 && var2 <= 20) {
         FactionBase var4 = SafehouseManager.getInstance().getBaseForNPC(var0);
         if (var4 == null) {
            return false;
         } else {
            long var5 = System.currentTimeMillis();
            housekeep(var5);
            String var7 = var1.trim();
            int var8 = maxRequestQuantity(var0, var7);
            if (var8 < var2) {
               logCookRequest(var0, var7, "rejected quantity=" + var2 + " available=" + var8);
               return false;
            } else {
               if (!hasActiveFoodPlan(var0) && hasOnlyIdleWait(var0)) {
                  var0.getTaskRunner().reset(var0);
               }

               if (!hasActiveFoodWork(var0) && !hasQueuedCookRequest(var0, var5)) {
                  int var11 = Math.max(0, var2 - 1);
                  if (var11 > availableQueueUnits(var0, var5)) {
                     return false;
                  } else {
                     SafehouseFoodSystem.CookRequest var10 = var3 != null ? new SafehouseFoodSystem.CookRequest(var7, 1, var5, "", "", var3) : null;
                     if (!startCookRequest(var0, var4, var7, var5, "manual", var10)) {
                        return false;
                     } else if (var11 > 0 && !enqueueCookRequest(var0, var7, var11, var5, var3)) {
                        logCookRequest(var0, var7, "started first request but failed to queue remaining=" + var11);
                        return false;
                     } else {
                        if (var11 > 0) {
                           logCookRequest(var0, var7, "started first request and queued remaining=" + var11);
                        }

                        return true;
                     }
                  }
               } else {
                  boolean var9 = enqueueCookRequest(var0, var7, var2, var5, var3);
                  logCookRequest(var0, var7, var9 ? "queued quantity=" + var2 + "; " + describeActiveFoodWork(var0) : "queue full quantity=" + var2);
                  return var9;
               }
            }
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean requestRecipeDeliveries(IsoNPC var0, String var1, List<IsoPlayer> var2) {
      return requestRecipeDeliveries(var0, var1, var2, var2 != null ? var2.size() : 0, 0, 0);
   }

   public static synchronized boolean requestRecipeDeliveries(IsoNPC var0, String var1, List<IsoPlayer> var2, int var3, int var4, int var5) {
      if (var0 != null
         && var0.getNPCData() != null
         && NPCManager.isBaseResident(var0.getNPCData())
         && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.COOK
         && !var0.isDead()
         && !var0.isAsleep()
         && var0.getVehicle() == null
         && var2 != null
         && !var2.isEmpty()
         && var3 >= 1
         && var3 <= 20
         && var4 >= 0
         && var5 >= 0
         && var4 + var5 + var2.size() == var3) {
         for (IsoPlayer var7 : var2) {
            if (!isValidDirectRecipient(var7)) {
               return false;
            }
         }

         if (maxRequestQuantity(var0, var1) < var2.size()) {
            return false;
         } else {
            long var12 = System.currentTimeMillis();
            FactionBase var8 = SafehouseManager.getInstance().getBaseForNPC(var0);
            String var9 = var1 != null ? var1.trim() : "";
            if (var8 == null || var9.isEmpty()) {
               return false;
            } else if (!hasActiveFoodWork(var0) && !hasQueuedCookRequest(var0, var12)) {
               if (availableQueueUnits(var0, var12) < var2.size() - 1) {
                  return false;
               } else {
                  SafehouseFoodSystem.CookRequest var13 = new SafehouseFoodSystem.CookRequest(var9, 1, var12, "", "", (IsoPlayer)var2.get(0));
                  if (!startCookRequest(var0, var8, var9, var12, "direct order", var13)) {
                     return false;
                  } else {
                     for (int var14 = 1; var14 < var2.size(); var14++) {
                        if (!enqueueCookRequest(var0, var9, 1, var12, (IsoPlayer)var2.get(var14))) {
                           return false;
                        }
                     }

                     DIRECT_DELIVERY_RESULTS.put(ownerKey(var0), new SafehouseFoodSystem.DirectDeliveryResult(var9, var3, var4, var5));
                     checkpointDirectDelivery(var0, var9);
                     return true;
                  }
               }
            } else if (availableQueueUnits(var0, var12) < var2.size()) {
               return false;
            } else {
               for (IsoPlayer var11 : var2) {
                  if (!enqueueCookRequest(var0, var9, 1, var12, var11)) {
                     return false;
                  }
               }

               DIRECT_DELIVERY_RESULTS.put(ownerKey(var0), new SafehouseFoodSystem.DirectDeliveryResult(var9, var3, var4, var5));
               checkpointDirectDelivery(var0, var9);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean resumeRecipeDeliveries(IsoNPC var0, String var1, List<IsoPlayer> var2, int var3, int var4, int var5) {
      if (var0 != null && var2 != null && var3 >= 1 && var3 <= 20 && var4 >= 0 && var5 >= 0 && var4 + var5 + var2.size() == var3) {
         String var6 = safeText(var1, "").trim();
         if (var6.isEmpty()) {
            return false;
         } else {
            SafehouseFoodSystem.DirectDeliveryResult var7 = DIRECT_DELIVERY_RESULTS.get(ownerKey(var0));
            if (var7 != null && var6.equals(var7.recipeId)) {
               return true;
            } else {
               ArrayList var8 = new ArrayList(var2);

               while (!var8.isEmpty() && clearMarkedServing(((IsoPlayer)var8.get(0)).getInventory(), var6)) {
                  var4++;
                  var8.remove(0);
               }

               SafehouseFoodSystem.DirectDeliveryResult var9 = new SafehouseFoodSystem.DirectDeliveryResult(var6, var3, var4, var5);
               if (var8.isEmpty()) {
                  DIRECT_DELIVERY_RESULTS.put(ownerKey(var0), var9);
                  checkpointDirectDelivery(var0, var6);
                  return true;
               } else if (availableQueueUnits(var0, System.currentTimeMillis()) < var8.size() - 1) {
                  return false;
               } else {
                  Food var10 = markedServing(var0.getInventory(), var6);
                  boolean var11 = currentCookPlan(var0) != null || RECIPE_COOKING.hasActiveJob(var0);
                  if (var10 == null && !var11) {
                     return false;
                  } else {
                     DIRECT_DELIVERY_RESULTS.put(ownerKey(var0), var9);
                     SafehouseFoodSystem.ActiveCookRequest var12 = new SafehouseFoodSystem.ActiveCookRequest(var6, "", "", (IsoPlayer)var8.get(0));
                     if (var10 != null) {
                        startMealDelivery(var0, var12, Collections.singletonList(var10), System.currentTimeMillis());
                     } else {
                        ACTIVE_COOK_REQUESTS.put(ownerKey(var0), var12);
                     }

                     long var13 = System.currentTimeMillis();

                     for (int var15 = 1; var15 < var8.size(); var15++) {
                        if (!enqueueCookRequest(var0, var6, 1, var13, (IsoPlayer)var8.get(var15))) {
                           return false;
                        }
                     }

                     checkpointDirectDelivery(var0, var6);
                     return true;
                  }
               }
            }
         }
      } else {
         return false;
      }
   }

   public static synchronized boolean hasDirectDeliveryState(IsoNPC var0, String var1) {
      if (var0 == null) {
         return false;
      } else {
         SafehouseFoodSystem.DirectDeliveryResult var2 = DIRECT_DELIVERY_RESULTS.get(ownerKey(var0));
         return var2 != null && safeText(var1, "").trim().equals(var2.recipeId);
      }
   }

   public static synchronized boolean hasPendingDirectDeliveries(IsoNPC var0, String var1) {
      if (var0 == null) {
         return false;
      } else {
         String var2 = var1 != null ? var1.trim() : "";
         ArrayList<SafehouseFoodSystem.CookRequest> var3 = COOK_REQUESTS.get(ownerKey(var0));
         if (var3 != null) {
            for (SafehouseFoodSystem.CookRequest var5 : var3) {
               if (var5 != null && var5.directRecipient != null && var2.equals(var5.recipeId)) {
                  return true;
               }
            }
         }

         SafehouseFoodSystem.ActiveCookRequest var6 = ACTIVE_COOK_REQUESTS.get(ownerKey(var0));
         if (var6 != null && var6.directRecipient != null && var2.equals(var6.recipeId)) {
            return true;
         } else {
            SafehouseFoodSystem.MealDeliveryPlan var7 = currentMealDelivery(var0);
            return var7 != null && var7.directRecipient != null && var2.equals(var7.recipeId);
         }
      }
   }

   public static synchronized int[] takeDirectDeliveryResult(IsoNPC var0, String var1) {
      if (var0 == null) {
         return new int[]{0, 0, 0};
      } else {
         String var2 = ownerKey(var0);
         SafehouseFoodSystem.DirectDeliveryResult var3 = DIRECT_DELIVERY_RESULTS.get(var2);
         String var4 = var1 != null ? var1.trim() : "";
         if (var3 != null && var4.equals(var3.recipeId)) {
            DIRECT_DELIVERY_RESULTS.remove(var2);
            return new int[]{var3.ordered, var3.delivered, var3.failed};
         } else {
            return new int[]{0, 0, 0};
         }
      }
   }

   private static boolean startCookRequest(IsoNPC var0, FactionBase var1, String var2, long var3, String var5) {
      return startCookRequest(var0, var1, var2, var3, var5, null);
   }

   private static boolean startCookRequest(IsoNPC var0, FactionBase var1, String var2, long var3, String var5, SafehouseFoodSystem.CookRequest var6) {
      if (var0 == null || var1 == null || var2 == null || var2.trim().isEmpty()) {
         return false;
      } else if (var2.startsWith("COOK_ITEM:")) {
         SafehouseFoodSystem.CookPlan var9 = findCookPlanByItemType(var0, var1, var2.substring("COOK_ITEM:".length()), var3);
         if (var9 == null) {
            String var8 = describeCookRequestFailure(var0, var1, var2, var3);
            logCookRequest(var0, var2, "failed; " + var8);
            reportCookStartFailure(var0, var8, null);
            return false;
         } else {
            clearPlan(var0);
            clearCookPlan(var0);
            var9.requestedRecipeId = var2;
            if (!reserveCookPlan(var0, var9, var3)) {
               logCookRequest(var0, var2, "failed; selected cook item is reserved by another NPC");
               return false;
            } else {
               clearMealRequest(var0);
               var0.getBlackboard().set("safehouse.food.cookPlan", var9);
               var0.getBlackboard().set("safehouse.food.cooldown", 0.0F);
               var0.getTaskRunner().reset(var0);
               setTask(var0, "COOK_DIRECT_FETCH");
               if (!queueCookMove(var0, var9, var9.sourcePoint, SafehouseFoodSystem.CookStep.MOVE_SOURCE)) {
                  abandonCookPlan(var0, var9, var5 + " direct cook move queue unavailable");
                  return false;
               } else {
                  beginActiveCookRequest(var0, var2, var6);
                  return true;
               }
            }
         }
      } else {
         clearPlan(var0);
         clearCookPlan(var0);
         RecipeCookingService.StartResult var7 = RECIPE_COOKING.start(var0, var1, var2, var3, var6 != null && var6.requiresDelivery());
         if (!var7.started) {
            logCookRequest(var0, var2, "failed; " + safeText(var7.reason, "recipe unavailable"));
            reportCookStartFailure(var0, var7.reason, var7.inspection);
            return false;
         } else {
            clearMealRequest(var0);
            recordRecipeReturnItems(var0, var7.inspection != null ? var7.inspection.plan : null);
            var0.getBlackboard().set("safehouse.food.cooldown", 0.0F);
            beginActiveCookRequest(var0, var2, var6);
            return true;
         }
      }
   }

   public static boolean tick(IsoNPC var0, float var1, boolean var2) {
      if (var0 == null || var0.getNPCData() == null) {
         return false;
      } else if (!NPCManager.isBaseResident(var0.getNPCData())) {
         SafehouseFoodSystem.MealRequest var21 = REQUESTS.get(ownerKey(var0));
         if (var21 != null) {
            cancelMealTicket(var21.requestId, "requester left the safehouse");
         }

         var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
         SafehouseFoodSystem.MealDeliveryPlan var4 = currentMealDelivery(var0);
         if (var4 != null) {
            releaseDeliveryReservation(var0, var4);
            var0.getBlackboard().remove("safehouse.food.mealDeliveryPlan");
            cancelMealTicket(var4.orderId, "cook left the safehouse");
         }

         if (RECIPE_COOKING.hasActiveJob(var0)) {
            RECIPE_COOKING.cancel(var0, "cook is no longer assigned to the safehouse");
            completeActiveCookRequest(var0);
         }

         if (currentPlan(var0) != null) {
            clearPlan(var0);
         }

         if (currentCookPlan(var0) != null) {
            clearCookPlan(var0);
            completeActiveCookRequest(var0);
         }

         COOK_RETURN_SESSIONS.remove(ownerKey(var0));
         return false;
      } else {
         long var3 = System.currentTimeMillis();
         RecipeCookingService.Event var5 = RECIPE_COOKING.maintainReservations(var0, var3);
         if (var5.terminal()) {
            return handleRecipeEvent(var0, var5);
         } else {
            housekeep(var3);
            if (var2 || var0.getVehicle() != null || var0.isAsleep() || var0.isDead()) {
               SafehouseFoodSystem.MealSearchPlan var22 = currentMealSearch(var0);
               SafehouseFoodSystem.MealRequest var23 = REQUESTS.get(ownerKey(var0));
               if (var22 != null) {
                  var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
                  var0.getTaskRunner().reset(var0);
               }

               if (var23 != null
                  && (
                     var23.state == SafehouseFoodSystem.MealRequestState.SEARCHING_STORAGE
                        || var23.state == SafehouseFoodSystem.MealRequestState.APPROACHING_COOK
                  )) {
                  var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
                  var0.getTaskRunner().reset(var0);
                  if (var0.isDead()) {
                     cancelMealTicket(var23.requestId, "requester died");
                  } else {
                     Stats var24 = var0.getStats();
                     float var26 = var24 != null ? var24.get(CharacterStat.HUNGER) : var23.hunger;
                     deferMealRequest(
                        var0,
                        var23,
                        var26,
                        var2
                           ? NPCTranslation.text("IGUI_NPCFW_Cooking_MealSearchPausedThreat", "Meal search paused by a nearby threat.")
                           : NPCTranslation.text("IGUI_NPCFW_Cooking_MealSearchPausedRequester", "Meal search paused while the requester is unavailable."),
                        var3
                     );
                  }
               }

               SafehouseFoodSystem.MealDeliveryPlan var25 = currentMealDelivery(var0);
               if (var25 != null) {
                  var0.getTaskRunner().reset(var0);
                  var25.pendingTask = null;
                  if (var0.isDead()) {
                     releaseDeliveryReservation(var0, var25);
                     var0.getBlackboard().remove("safehouse.food.mealDeliveryPlan");
                     cancelMealTicket(var25.orderId, "cook died during delivery");
                  }
               }

               SafehouseFoodSystem.CookingReturnSession var27 = COOK_RETURN_SESSIONS.get(ownerKey(var0));
               if (var27 != null) {
                  if (hasCookingReturnTask(var0)) {
                     cancelCookingReturnTasks(var0);
                  }

                  var27.clearPendingTasks();
                  var27.returning = false;
               }

               if (var0.isDead()) {
                  COOK_RETURN_SESSIONS.remove(ownerKey(var0));
               }

               boolean var28 = RECIPE_COOKING.hasActiveJob(var0) && !var0.isDead();
               SafehouseFoodSystem.CookPlan var29 = currentCookPlan(var0);
               boolean var30 = var29 != null && !var0.isDead();
               if (RECIPE_COOKING.hasActiveJob(var0)) {
                  if (var0.isDead()) {
                     RECIPE_COOKING.cancel(var0, "cook died");
                     completeActiveCookRequest(var0);
                  } else {
                     RECIPE_COOKING.interrupt(var0, var2 ? "nearby threat" : "cook unavailable");
                     setTask(var0, "COOK_RECIPE_INTERRUPTED");
                  }
               }

               if (currentPlan(var0) != null) {
                  clearPlan(var0);
               }

               if (var29 != null) {
                  if (var0.isDead()) {
                     completeActiveCookRequest(var0);
                     clearCookPlan(var0);
                  } else {
                     pauseCookPlan(var0, var29, var3, var2 ? "nearby threat" : "cook unavailable");
                  }
               }

               if (!var28 && !var30) {
                  setFoodIdle(var0);
               }

               return false;
            } else if (SafehouseHaulerJob.isHandlingCorpse(var0)) {
               return false;
            } else {
               FactionBase var6 = SafehouseManager.getInstance().getBaseForNPC(var0);
               recoverUsedItems(var0, var6, var3);
               refreshKitchenAvailabilityRevision(var6, var3);
               SafehouseJob var7 = SafehouseJob.fromString(var0.getNPCData().safehouseJob);
               boolean var8 = var7 == SafehouseJob.COOK;
               if (var8 && !RECIPE_COOKING.hasActiveJob(var0) && currentCookPlan(var0) == null && recoverInterruptedCooking(var0, var6, var3)) {
                  return tickCookPlan(var0, currentCookPlan(var0));
               } else if (!var8 && RECIPE_COOKING.hasActiveJob(var0)) {
                  return handleRecipeEvent(
                     var0, RECIPE_COOKING.cancel(var0, NPCTranslation.text("IGUI_NPCFW_Cooking_NoLongerCook", "NPC is no longer assigned as cook."))
                  );
               } else if (!var8 && currentCookPlan(var0) != null) {
                  requeueActiveCookRequest(var0, NPCTranslation.text("IGUI_NPCFW_Cooking_NoLongerCook", "NPC is no longer assigned as cook."));
                  clearCookPlan(var0);
                  return false;
               } else {
                  SafehouseFoodSystem.FoodPlan var9 = currentPlan(var0);
                  if (var9 != null && !var9.isValid(var0)) {
                     abandonPlan(var0, var9, "invalid plan");
                     var9 = null;
                  }

                  if (var9 != null) {
                     renewReservation(var0, var9, var3);
                     return tickPlan(var0, var9);
                  } else {
                     Stats var10 = var0.getStats();
                     float var11 = var10 != null ? var10.get(CharacterStat.HUNGER) : 0.0F;
                     boolean var12 = var11 >= 0.15F;
                     boolean var13 = var12 && hasSafeInventoryFood(var0, var11);
                     boolean var14 = false;
                     SafehouseFoodSystem.MealRequest var15 = REQUESTS.get(ownerKey(var0));
                     SafehouseFoodSystem.MealSearchPlan var16 = currentMealSearch(var0);
                     if (!var12 && var15 != null && var15.state != SafehouseFoodSystem.MealRequestState.HANDOFF) {
                        var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
                        clearMealRequest(var0);
                        var15 = null;
                        var16 = null;
                     }

                     if (var16 != null) {
                        return tickMealStorageSearch(var0, var6, var16, var11, var3);
                     } else {
                        if (var15 != null && var15.state == SafehouseFoodSystem.MealRequestState.DEFERRED) {
                           var15.hunger = var11;
                           var15.emergency = var11 >= 0.45F;
                           var15.lastSeenMs = var3;
                           if (var13) {
                              clearMealRequest(var0);
                              SelfCareCoordinator.wakeForInventoryFood(var0);
                              setTask(var0, "FOOD_EAT");
                              return false;
                           }

                           boolean var17 = var8 && var11 < 0.45F && hasQueuedCookRequest(var0, var3);
                           if (shouldRetryDeferredMeal(var15, var11, var3) && !var17) {
                              if (var6 != null && var6.storageAssignments != null && !var6.storageAssignments.isEmpty()) {
                                 return beginMealStorageSearch(var0, var6, var11, var3);
                              }

                              deferMealRequest(
                                 var0, var15, var11, NPCTranslation.text("IGUI_NPCFW_Cooking_NoFoodStorage", "No food storage is assigned."), var3
                              );
                              return false;
                           }

                           if (!var8) {
                              return false;
                           }

                           var14 = true;
                        }

                        if (var15 != null && var15.state == SafehouseFoodSystem.MealRequestState.APPROACHING_COOK) {
                           boolean var33 = tickMealCookContact(var0, var6, var15, var11, var3);
                           return var15.state == SafehouseFoodSystem.MealRequestState.QUEUED ? false : var33;
                        } else {
                           if (var15 != null
                              && (
                                 var15.state == SafehouseFoodSystem.MealRequestState.QUEUED
                                    || var15.state == SafehouseFoodSystem.MealRequestState.COOKING
                                    || var15.state == SafehouseFoodSystem.MealRequestState.DELIVERY
                                    || var15.state == SafehouseFoodSystem.MealRequestState.HANDOFF
                                    || var15.state == SafehouseFoodSystem.MealRequestState.DELIVERED
                              )) {
                              var15.hunger = var11;
                              var15.emergency = var11 >= 0.45F;
                              var15.lastSeenMs = var3;
                              if (var13) {
                                 clearMealRequest(var0);
                                 SelfCareCoordinator.wakeForInventoryFood(var0);
                                 setTask(var0, "FOOD_EAT");
                                 return false;
                              }

                              if (var15.state == SafehouseFoodSystem.MealRequestState.HANDOFF) {
                                 setTask(var0, "WAIT_MEAL_DELIVERY");
                                 return true;
                              }

                              if (var15.state == SafehouseFoodSystem.MealRequestState.QUEUED && var11 >= 0.45F && var6 != null) {
                                 SafehouseFoodSystem.FoodCandidate var31 = findBestFood(var6, var0, var11, true, true, var3);
                                 if (var31 != null) {
                                    String var18 = var15.requestId;
                                    cancelMealTicket(var18, "emergency food became necessary");
                                    if (reserveFood(var0, var31.reservationKey, var3)) {
                                       beginFoodPlan(var0, var31);
                                       return true;
                                    }
                                 }
                              }

                              if (!var8) {
                                 return false;
                              }

                              var14 = true;
                           }

                           if (RECIPE_COOKING.hasActiveJob(var0)) {
                              return handleRecipeEvent(var0, RECIPE_COOKING.tick(var0, var3));
                           } else {
                              SafehouseFoodSystem.MealDeliveryPlan var32 = currentMealDelivery(var0);
                              if (var32 != null) {
                                 return tickMealDelivery(var0, var6, var32, var3);
                              } else if (tickCookingReturns(var0, var6, var3, var8)) {
                                 return true;
                              } else {
                                 if (!var12) {
                                    clearMealRequest(var0);
                                    if (!var8) {
                                       setFoodIdle(var0);
                                       return false;
                                    }
                                 } else if (var13) {
                                    clearMealRequest(var0);
                                    SelfCareCoordinator.wakeForInventoryFood(var0);
                                    setTask(var0, "FOOD_EAT");
                                    return false;
                                 }

                                 int var34 = pendingRequestCount(var6, var3);
                                 if (var8) {
                                    updateCookStatus(var0, var6, var34, var3);
                                    SafehouseFoodSystem.CookPlan var19 = currentCookPlan(var0);
                                    if (var19 != null && !var19.isValid(var0)) {
                                       abandonCookPlan(var0, var19, "invalid cook plan");
                                       var19 = null;
                                    }

                                    if (var19 != null) {
                                       renewReservation(var0, var19, var3);
                                       return tickCookPlan(var0, var19);
                                    }

                                    if (var6 != null && SafehouseHaulerJob.tick(var0, var1, false)) {
                                       return true;
                                    }

                                    if (var6 != null && hasQueuedCookRequest(var0, var3)) {
                                       if (tryStartQueuedCookRequest(var0, var6, var3)) {
                                          return true;
                                       }

                                       if (hasQueuedCookRequest(var0, var3)) {
                                          setTask(var0, "COOK_REQUEST_QUEUED " + queuedCookRequestCount(var0, var3));
                                          return true;
                                       }
                                    }

                                    if (var6 != null && tryStartPantryStock(var0, var6, var34, var3)) {
                                       return true;
                                    }
                                 }

                                 if (var14) {
                                    return false;
                                 } else if (!var12) {
                                    if (var8) {
                                       updateCookStatus(var0, var6, pendingRequestCount(var6, var3), var3);
                                    } else {
                                       setFoodIdle(var0);
                                    }

                                    return false;
                                 } else {
                                    float var35 = var0.getBlackboard().getFloat("safehouse.food.cooldown", 0.0F);
                                    if (var35 > 0.0F) {
                                       var0.getBlackboard().set("safehouse.food.cooldown", Math.max(0.0F, var35 - var1));
                                       return false;
                                    } else if (var6 != null && !var6.storageAssignments.isEmpty()) {
                                       return beginMealStorageSearch(var0, var6, var11, var3);
                                    } else {
                                       SafehouseFoodSystem.MealRequest var20 = registerMealRequest(var0, var11, var11 >= 0.45F, var3);
                                       deferMealRequest(
                                          var0, var20, var11, NPCTranslation.text("IGUI_NPCFW_Cooking_NoFoodStorage", "No food storage is assigned."), var3
                                       );
                                       return false;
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

   private static boolean beginMealStorageSearch(IsoNPC var0, FactionBase var1, float var2, long var3) {
      if (var0 != null && var1 != null) {
         SafehouseFoodSystem.MealRequest var5 = registerMealRequest(var0, var2, var2 >= 0.45F, var3);
         var5.state = SafehouseFoodSystem.MealRequestState.SEARCHING_STORAGE;
         ArrayList var6 = mealSearchStorages(var1, var0);
         SafehouseFoodSystem.MealSearchPlan var7 = new SafehouseFoodSystem.MealSearchPlan(var6);
         var0.getBlackboard().set("safehouse.food.mealSearchPlan", var7);
         var0.getTaskRunner().reset(var0);
         setTask(var0, "FOOD_CHECK_STORAGE");
         if (var6.isEmpty()) {
            var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
            return beginMealContactOrFallback(var0, var1, var5, var2, var3);
         } else if (queueMealSearchMove(var0, var7)) {
            return true;
         } else {
            var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
            deferMealRequest(
               var0, var5, var2, NPCTranslation.text("IGUI_NPCFW_Cooking_FoodStoragePathFailed", "Could not start a path to assigned food storage."), var3
            );
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean tickMealStorageSearch(IsoNPC var0, FactionBase var1, SafehouseFoodSystem.MealSearchPlan var2, float var3, long var4) {
      if (var0 != null && var2 != null) {
         SafehouseFoodSystem.MealRequest var6 = REQUESTS.get(ownerKey(var0));
         if (var6 == null) {
            var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
            return false;
         } else if (var1 == null) {
            var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
            deferMealRequest(
               var0, var6, var3, NPCTranslation.text("IGUI_NPCFW_Cooking_NoSafehouseForMealSearch", "No safehouse is available for meal search."), var4
            );
            return false;
         } else {
            var6.hunger = var3;
            var6.emergency = var3 >= 0.45F;
            var6.lastSeenMs = var4;
            FactionBase.StorageAssignment var7 = var2.currentStorage();
            if (var7 == null) {
               var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
               return beginMealContactOrFallback(var0, var1, var6, var3, var4);
            } else {
               ItemContainer var8 = SafehouseStorageAccess.resolveStorage(var7);
               if (var8 == null) {
                  var2.nextStorage();
                  return queueMealSearchMove(var0, var2);
               } else if (NPCContainerAccess.canReachContainer(var0, var8)) {
                  SafehouseFoodSystem.FoodCandidate var9 = findBestFoodInStorage(var7, var8, var0, var3, var4, false);
                  if (var9 != null && reserveFood(var0, var9.reservationKey, var4)) {
                     var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
                     beginFoodPlan(var0, var9);
                     return true;
                  } else {
                     var2.nextStorage();
                     if (var2.currentStorage() != null) {
                        return queueMealSearchMove(var0, var2);
                     } else {
                        var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
                        return beginMealContactOrFallback(var0, var1, var6, var3, var4);
                     }
                  }
               } else if (hasRunnableTask(var0)) {
                  setTask(var0, "FOOD_CHECK_STORAGE");
                  return true;
               } else if (var2.moveAttempts >= 2) {
                  var2.nextStorage();
                  return queueMealSearchMove(var0, var2);
               } else {
                  return queueMealSearchMove(var0, var2);
               }
            }
         }
      } else {
         return false;
      }
   }

   private static boolean queueMealSearchMove(IsoNPC var0, SafehouseFoodSystem.MealSearchPlan var1) {
      if (var0 != null && var1 != null) {
         for (FactionBase.StorageAssignment var2 = var1.currentStorage(); var2 != null; var2 = var1.currentStorage()) {
            NPCMoveTargets.Point var3 = SafehouseStorageAccess.reachableStoragePoint(var0, var2);
            if (var3 != null) {
               var1.targetPoint = var3;
               if (hasRunnableTask(var0)) {
                  return true;
               }

               NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var3, "SafehouseFood");
               if (var4 != null) {
                  NPCMoveTargets.markWalkOnly(var4);
                  var0.getTaskRunner().addTask(var0, tagTask(var4, "SafehouseFood"));
                  var1.moveAttempts++;
                  setTask(var0, "FOOD_CHECK_STORAGE");
                  return true;
               }
            }

            var1.nextStorage();
         }

         return false;
      } else {
         return false;
      }
   }

   private static ArrayList<FactionBase.StorageAssignment> mealSearchStorages(FactionBase var0, IsoNPC var1) {
      ArrayList var2 = new ArrayList();
      ArrayList var3 = new ArrayList();
      ArrayList var4 = new ArrayList();
      ArrayList var5 = new ArrayList();
      ArrayList var6 = new ArrayList();
      if (var0 != null && var0.storageAssignments != null) {
         for (FactionBase.StorageAssignment var8 : var0.storageAssignments) {
            if (SafehouseStorageAccess.allowsTaking(var8)
               && isFoodStorage(var8)
               && SafehouseStorageAccess.resolveStorage(var8) != null
               && SafehouseStorageAccess.storagePoint(var1, var8) != null) {
               var6.add(var8);
               if (SafehouseStorageAccess.hasRole(var8, "FOOD_COOKED")) {
                  var2.add(var8);
               }

               if (SafehouseStorageAccess.hasRole(var8, "FOOD_READY")) {
                  var3.add(var8);
               }

               if (SafehouseStorageAccess.hasRole(var8, "FOOD_GENERAL") || SafehouseStorageAccess.hasRole(var8, "FOOD")) {
                  var4.add(var8);
               }

               if (SafehouseStorageAccess.hasRole(var8, "FOOD_FRESH")) {
                  var5.add(var8);
               }
            }
         }

         ArrayList var9 = new ArrayList();
         appendMealSearchStorages(var9, var2, var1);
         appendMealSearchStorages(var9, var3, var1);
         appendMealSearchStorages(var9, var4, var1);
         appendMealSearchStorages(var9, var5, var1);
         appendMealSearchStorages(var9, var6, var1);
         return var9;
      } else {
         return var6;
      }
   }

   private static void appendMealSearchStorages(ArrayList<FactionBase.StorageAssignment> var0, ArrayList<FactionBase.StorageAssignment> var1, IsoNPC var2) {
      var1.sort((var1x, var2x) -> Float.compare(storageDistanceSq(var2, var1x), storageDistanceSq(var2, var2x)));

      for (FactionBase.StorageAssignment var4 : var1) {
         if (!var0.contains(var4)) {
            var0.add(var4);
         }
      }
   }

   private static float storageDistanceSq(IsoNPC var0, FactionBase.StorageAssignment var1) {
      NPCMoveTargets.Point var2 = var0 != null ? SafehouseStorageAccess.storagePoint(var0, var1) : null;
      return var0 != null && var2 != null ? NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var2.x, var2.y) : Float.MAX_VALUE;
   }

   private static SafehouseFoodSystem.FoodCandidate findBestFoodInStorage(
      FactionBase.StorageAssignment var0, ItemContainer var1, IsoNPC var2, float var3, long var4, boolean var6
   ) {
      if (SafehouseStorageAccess.allowsTaking(var0) && var1 != null && var2 != null && var1.getItems() != null) {
         SafehouseFoodSystem.FoodCandidate var7 = null;
         float var8 = Float.MAX_VALUE;
         float var9 = Math.max(0.03F, var3 - 0.05F);
         NPCMoveTargets.Point var10 = SafehouseStorageAccess.storagePoint(var2, var0);
         if (var10 == null) {
            return null;
         } else {
            for (InventoryItem var12 : containerTreeItems(var1)) {
               if (var12 instanceof Food && var12.getContainer() != null) {
                  Food var13 = (Food)var12;
                  if (hasHungerRelief(var13) && var2.getInventory().hasRoomFor(var2, var13)) {
                     String var14 = foodItemKey(var0, var13);
                     if (!isReservedByOther(var2, var14, var4)) {
                        SafehouseFoodSystem.FoodCategory var15 = classifyFood(var13);
                        if (canUseForMeal(var15, var6, true, var3)) {
                           float var16 = hungerRelief(var13);
                           float var17 = Math.abs(var16 - var9);
                           if (var17 < var8) {
                              var8 = var17;
                              var7 = new SafehouseFoodSystem.FoodCandidate(var0, var12.getContainer(), var13, var10, var14);
                           }
                        }
                     }
                  }
               }
            }

            return var7;
         }
      } else {
         return null;
      }
   }

   private static boolean beginMealContactOrFallback(IsoNPC var0, FactionBase var1, SafehouseFoodSystem.MealRequest var2, float var3, long var4) {
      if (var0 != null && var1 != null && var2 != null) {
         if (var3 >= 0.45F) {
            SafehouseFoodSystem.FoodCandidate var6 = findBestFood(var1, var0, var3, true, true, var4);
            if (var6 != null && reserveFood(var0, var6.reservationKey, var4)) {
               beginFoodPlan(var0, var6);
               return true;
            }
         }

         SafehouseFoodSystem.AutomaticCookAssessment var9 = assessAutomaticCookChoice(var1, var0, var4);
         SafehouseFoodSystem.AutomaticCookChoice var7 = var9.choice;
         if (var7 == null) {
            SafehouseFoodSystem.FoodCandidate var8 = findBestFood(var1, var0, var3, true, true, var4);
            if (var8 != null && reserveFood(var0, var8.reservationKey, var4)) {
               beginFoodPlan(var0, var8);
               return true;
            } else {
               if (foodSupplyIsLow(var0, var1, var4)) {
                  GibberishBridge.emit(var0, "safehouse.food_low");
               }

               deferMealRequest(
                  var0,
                  var2,
                  var3,
                  safeText(
                     var9.blockedReason, NPCTranslation.text("IGUI_NPCFW_Cooking_NoMealFoodAvailable", "No cooked, cookable, or emergency food is available.")
                  ),
                  var4
               );
               return false;
            }
         } else {
            var2.cookNpcId = ownerKey(var7.cook);
            var2.recipeId = var7.requestId;
            var2.state = SafehouseFoodSystem.MealRequestState.APPROACHING_COOK;
            var2.contactAttempts = 0;
            var2.lastSeenMs = var4;
            var0.getTaskRunner().reset(var0);
            setTask(var0, "FOOD_REQUEST_COOK");
            if (queueMoveToCook(var0, var2, var7.cook)) {
               return true;
            } else {
               deferMealRequest(
                  var0, var2, var3, NPCTranslation.text("IGUI_NPCFW_Cooking_CookPathFailed", "Could not start a path to the assigned cook."), var4
               );
               return false;
            }
         }
      } else {
         return false;
      }
   }

   private static boolean tickMealCookContact(IsoNPC var0, FactionBase var1, SafehouseFoodSystem.MealRequest var2, float var3, long var4) {
      if (var0 != null && var1 != null && var2 != null) {
         var2.hunger = var3;
         var2.emergency = var3 >= 0.45F;
         var2.lastSeenMs = var4;
         IsoNPC var6 = NPCManager.getInstance().getNPC(var2.cookNpcId);
         if (!isAvailableCook(var6) || SafehouseManager.getInstance().getBaseForNPC(var6) != var1) {
            return beginMealContactOrFallback(var0, var1, var2, var3, var4);
         } else if (charactersAreNear(var0, var6, 2.7224998F)) {
            List var7 = automaticMealInspections(var6, var1, var4);
            SafehouseFoodSystem.AutomaticDirectAssessment var8 = assessAutomaticDirectMeal(var6, var1, var4);
            SafehouseFoodSystem.AutomaticCookChoice var9 = chooseAutomaticMealChoice(var6, var7, var8);
            if (var9 == null) {
               RecipeInspection var10 = closestBlockedMeal(var7);
               String var11 = !var8.blockedReason.isEmpty()
                  ? var8.blockedReason
                  : (
                     var10 != null
                        ? safeText(var10.name, var10.id) + " - " + safeText(var10.blockedReason, var10.statusLabel)
                        : NPCTranslation.text("IGUI_NPCFW_Cooking_NoRequestableFoodRecipe", "The cook has no requestable food recipe.")
                  );
               deferMealRequest(
                  var0,
                  var2,
                  var3,
                  safeText(var11, NPCTranslation.text("IGUI_NPCFW_Cooking_NoLongerAvailableRecipe", "The cook no longer has an available recipe.")),
                  var4
               );
               return false;
            } else if (!enqueueNpcMealRequest(var6, var2, var9.requestId, var4)) {
               deferMealRequest(
                  var0,
                  var2,
                  var3,
                  NPCTranslation.text("IGUI_NPCFW_Cooking_QueueChanged", "The cook queue changed before the meal request could be added."),
                  var4
               );
               return false;
            } else {
               var0.getTaskRunner().reset(var0);
               setTask(var0, "WAIT_MEAL");
               DebugLog.log(
                  "[NPCFW] Meal request="
                     + var2.requestId
                     + " requester="
                     + var2.npcId
                     + " cook="
                     + var2.cookNpcId
                     + " queued recipe="
                     + safeLower(var2.recipeId)
               );
               return false;
            }
         } else if (hasRunnableTask(var0)) {
            setTask(var0, "FOOD_REQUEST_COOK");
            return true;
         } else if (var2.contactAttempts >= 3) {
            deferMealRequest(var0, var2, var3, NPCTranslation.text("IGUI_NPCFW_Cooking_CookUnreachable", "Could not reach the assigned cook."), var4);
            return false;
         } else if (queueMoveToCook(var0, var2, var6)) {
            return true;
         } else {
            var2.contactAttempts++;
            if (var2.contactAttempts >= 3) {
               deferMealRequest(var0, var2, var3, NPCTranslation.text("IGUI_NPCFW_Cooking_CookUnreachable", "Could not reach the assigned cook."), var4);
            }

            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean queueMoveToCook(IsoNPC var0, SafehouseFoodSystem.MealRequest var1, IsoNPC var2) {
      if (var0 != null && var1 != null && var2 != null && !hasRunnableTask(var0)) {
         NPCTask var3 = new NPCTask("MoveToSmart", var2.getX(), var2.getY(), NavGrid.levelOf(var2));
         NPCMoveTargets.markWalkOnly(var3);
         var0.getTaskRunner().addTask(var0, tagTask(var3, "SafehouseFood"));
         var1.contactAttempts++;
         return true;
      } else {
         return false;
      }
   }

   private static SafehouseFoodSystem.AutomaticCookAssessment assessAutomaticCookChoice(FactionBase var0, IsoNPC var1, long var2) {
      SafehouseFoodSystem.AutomaticCookChoice var4 = null;
      RecipeInspection var5 = null;
      int var6 = assignedCookCount(var1);
      int var7 = 0;
      int var8 = 0;
      String var9 = "";
      String var10 = "";

      for (IsoNPC var12 : new ArrayList<>(NPCManager.getInstance().getPhasedInNPCs())) {
         if (var12 != var1 && isAssignedCook(var12) && SafehouseManager.getInstance().getBaseForNPC(var12) == var0) {
            if (!isAvailableCook(var12)) {
               var9 = safeText(var9, describeUnavailableCook(var12));
            } else {
               var7++;
               if (availableQueueUnits(var12, var2) >= 1) {
                  var8++;
                  List var13 = automaticMealInspections(var12, var0, var2);
                  RecipeInspection var14 = closestBlockedMeal(var13);
                  if (var14 != null && (var5 == null || blockedMealScore(var14) < blockedMealScore(var5))) {
                     var5 = var14;
                  }

                  SafehouseFoodSystem.AutomaticDirectAssessment var15 = assessAutomaticDirectMeal(var12, var0, var2);
                  if (var10.isEmpty() && !var15.blockedReason.isEmpty()) {
                     var10 = var15.blockedReason;
                  }

                  SafehouseFoodSystem.AutomaticCookChoice var16 = chooseAutomaticMealChoice(var12, var13, var15);
                  if (var16 != null
                     && (
                        var4 == null
                           || var16.score < var4.score
                           || var16.score == var4.score
                              && NPCMoveTargets.distanceSq(var1.getX(), var1.getY(), var12.getX(), var12.getY())
                                 < NPCMoveTargets.distanceSq(var1.getX(), var1.getY(), var4.cook.getX(), var4.cook.getY())
                     )) {
                     var4 = var16;
                  }
               }
            }
         }
      }

      if (var4 != null) {
         return new SafehouseFoodSystem.AutomaticCookAssessment(var4, "");
      } else if (var6 == 0) {
         return new SafehouseFoodSystem.AutomaticCookAssessment(
            null, NPCTranslation.text("IGUI_NPCFW_Cooking_NoOtherCook", "No other safehouse NPC is assigned as cook.")
         );
      } else if (var7 == 0) {
         return new SafehouseFoodSystem.AutomaticCookAssessment(
            null, safeText(var9, NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedCookUnavailable", "The assigned cook is currently unavailable."))
         );
      } else if (var8 == 0) {
         return new SafehouseFoodSystem.AutomaticCookAssessment(null, NPCTranslation.text("IGUI_NPCFW_Cooking_QueueFull", "The cook queue is full."));
      } else if (!var10.isEmpty()) {
         return new SafehouseFoodSystem.AutomaticCookAssessment(null, var10);
      } else if (var5 != null) {
         String var17 = safeText(var5.name, var5.outputName);
         String var18 = safeText(var5.blockedReason, var5.statusLabel);
         return new SafehouseFoodSystem.AutomaticCookAssessment(
            null,
            NPCTranslation.text(
               "IGUI_NPCFW_Cooking_ClosestBlockedRecipe",
               "No recipe can currently be cooked; closest option: %1 - %2.",
               safeText(var17, var5.id),
               safeText(var18, NPCTranslation.text("IGUI_NPCFW_Common_Unavailable", "Unavailable"))
            )
         );
      } else {
         return new SafehouseFoodSystem.AutomaticCookAssessment(
            null, NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedCookNoRecipe", "The assigned cook has no requestable food recipe.")
         );
      }
   }

   private static SafehouseFoodSystem.AutomaticCookChoice chooseAutomaticMealChoice(
      IsoNPC var0, List<RecipeInspection> var1, SafehouseFoodSystem.AutomaticDirectAssessment var2
   ) {
      RecipeInspection var3 = chooseAutomaticMeal(var1);
      SafehouseFoodSystem.AutomaticCookChoice var4 = var3 != null ? new SafehouseFoodSystem.AutomaticCookChoice(var0, var3) : null;
      SafehouseFoodSystem.AutomaticCookChoice var5 = var2 != null ? var2.choice : null;
      if (var4 == null) {
         return var5;
      } else if (var5 == null) {
         return var4;
      } else {
         return var5.score <= var4.score ? var5 : var4;
      }
   }

   private static SafehouseFoodSystem.AutomaticDirectAssessment assessAutomaticDirectMeal(IsoNPC var0, FactionBase var1, long var2) {
      if (isAvailableCook(var0) && var1 != null) {
         SafehouseFoodSystem.AutomaticCookChoice var4 = null;
         String var5 = "";
         ArrayList var6 = new ArrayList();

         for (FactionBase.StorageAssignment var8 : var1.storageAssignments) {
            if (isFoodStorage(var8)) {
               ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var8);
               if (var9 != null && var9.getItems() != null) {
                  for (InventoryItem var11 : containerTreeItems(var9)) {
                     if (var11 instanceof Food && var11.getContainer() != null) {
                        Food var12 = (Food)var11;
                        if (SafehouseCookRequestScanner.isDirectCookRequestFood(var12)) {
                           String var13 = safeText(var12.getFullType(), "");
                           if (!var13.isEmpty() && !containsIgnoreCase(var6, var13)) {
                              var6.add(var13);
                              String var14 = "COOK_ITEM:" + var13;
                              SafehouseFoodSystem.CookPlan var15 = findCookPlanByItemType(var0, var1, var13, var2);
                              if (var15 != null && maxRequestQuantity(var0, var14) >= 1) {
                                 int var16 = 0;

                                 try {
                                    var16 = Math.max(0, Math.round(var12.getMinutesToCook()));
                                 } catch (Throwable var18) {
                                 }

                                 SafehouseFoodSystem.AutomaticCookChoice var17 = new SafehouseFoodSystem.AutomaticCookChoice(
                                    var0,
                                    var14,
                                    NPCTranslation.text("IGUI_NPCFW_Cooking_CookItem", "Cook %1", safeText(var12.getDisplayName(), var12.getType())),
                                    50000 + var16
                                 );
                                 if (var4 == null || var17.score < var4.score || var17.score == var4.score && var17.label.compareToIgnoreCase(var4.label) < 0) {
                                    var4 = var17;
                                 }
                              } else if (var5.isEmpty()) {
                                 var5 = NPCTranslation.text(
                                    "IGUI_NPCFW_Cooking_DirectOptionBlocked",
                                    "%1 - %2",
                                    NPCTranslation.text("IGUI_NPCFW_Cooking_CookItem", "Cook %1", safeText(var12.getDisplayName(), var12.getType())),
                                    describeDirectCookFailure(var0, var1, var13, var2)
                                 );
                              }
                           }
                        }
                     }
                  }
               }
            }
         }

         return new SafehouseFoodSystem.AutomaticDirectAssessment(var4, var5);
      } else {
         return new SafehouseFoodSystem.AutomaticDirectAssessment(null, "");
      }
   }

   private static List<RecipeInspection> automaticMealInspections(IsoNPC var0, FactionBase var1, long var2) {
      if (isAvailableCook(var0) && var1 != null) {
         CookingContextSnapshot var4 = RECIPE_COOKING.snapshot(var0, var1, var2);
         return RECIPE_COOKING.inspectAll(var4, queuedRecipeIds(var0, var2));
      } else {
         return Collections.emptyList();
      }
   }

   private static RecipeInspection chooseAutomaticMeal(List<RecipeInspection> var0) {
      RecipeInspection var1 = null;

      for (RecipeInspection var3 : var0) {
         if (var3 != null
            && var3.enabled
            && var3.plan != null
            && var3.capacity >= 1
            && (
               var1 == null
                  || automaticMealScore(var3) < automaticMealScore(var1)
                  || automaticMealScore(var3) == automaticMealScore(var1) && var3.name.compareToIgnoreCase(var1.name) < 0
            )) {
            var1 = var3;
         }
      }

      return var1;
   }

   private static RecipeInspection closestBlockedMeal(List<RecipeInspection> var0) {
      RecipeInspection var1 = null;
      if (var0 == null) {
         return null;
      } else {
         for (RecipeInspection var3 : var0) {
            if (var3 != null
               && (!var3.enabled || var3.plan == null || var3.capacity <= 0)
               && (
                  var1 == null
                     || blockedMealScore(var3) < blockedMealScore(var1)
                     || blockedMealScore(var3) == blockedMealScore(var1) && var3.name.compareToIgnoreCase(var1.name) < 0
               )) {
               var1 = var3;
            }
         }

         return var1;
      }
   }

   private static int blockedMealScore(RecipeInspection var0) {
      if (var0 == null) {
         return Integer.MAX_VALUE;
      } else {
         int var1 = var0.missingIngredients().size() + var0.missingTools().size();
         byte var2;
         switch (var0.status) {
            case MISSING_INGREDIENTS:
               var2 = 1;
               break;
            case MISSING_TOOLS:
               var2 = 2;
               break;
            case MISSING_TOOLS_AND_INGREDIENTS:
               var2 = 3;
               break;
            case MISSING_STATION:
               var2 = 4;
               break;
            case MISSING_STORAGE:
               var2 = 5;
               break;
            case LOCKED_SKILL:
               var2 = 6;
               break;
            case PIPELINE_ERROR:
               var2 = 8;
               break;
            default:
               var2 = 7;
         }

         return var1 * 100 + var2;
      }
   }

   private static int automaticMealScore(RecipeInspection var0) {
      return var0 != null && var0.plan != null ? var0.plan.stages.size() * 100000 + Math.max(0, var0.time) : Integer.MAX_VALUE;
   }

   private static boolean isAvailableCook(IsoNPC var0) {
      return isAssignedCook(var0) && !var0.isDead() && !var0.isAsleep() && var0.getVehicle() == null;
   }

   private static boolean isAssignedCook(IsoNPC var0) {
      return var0 != null
         && var0.getNPCData() != null
         && NPCManager.isBaseResident(var0.getNPCData())
         && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.COOK;
   }

   private static int assignedCookCount(IsoNPC var0) {
      int var1 = 0;
      String var2 = ownerKey(var0);
      NPCManager var3 = NPCManager.getInstance();
      FactionBase var4 = SafehouseManager.getInstance().getBaseForNPC(var0);
      if (var4 == null) {
         return 0;
      } else {
         for (NPCData var6 : var3.getAllNPCData()) {
            if (!var6.npcId.equals(var2)
               && NPCManager.isBaseResident(var6)
               && SafehouseManager.getInstance().getBaseForNPC(var6) == var4
               && SafehouseJob.fromString(var6.safehouseJob) == SafehouseJob.COOK) {
               var1++;
            }
         }

         return var1;
      }
   }

   private static String describeUnavailableCook(IsoNPC var0) {
      if (var0 == null || var0.getNPCData() == null) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedCookUnavailable", "The assigned cook is unavailable.");
      } else if (var0.isDead()) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedCookDead", "The assigned cook is dead.");
      } else if (var0.isAsleep()) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedCookAsleep", "The assigned cook is asleep.");
      } else {
         return var0.getVehicle() != null
            ? NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedCookInVehicle", "The assigned cook is inside a vehicle.")
            : NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedCookUnavailable", "The assigned cook is currently unavailable.");
      }
   }

   private static boolean charactersAreNear(IsoGameCharacter var0, IsoGameCharacter var1, float var2) {
      return var0 != null && var1 != null && NavGrid.levelOf(var0) == NavGrid.levelOf(var1)
         ? NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var1.getX(), var1.getY()) <= var2
         : false;
   }

   private static void beginFoodPlan(IsoNPC var0, SafehouseFoodSystem.FoodCandidate var1) {
      SafehouseFoodSystem.FoodPlan var2 = new SafehouseFoodSystem.FoodPlan(var1.storage, var1.sourceContainer, var1.food, var1.point, var1.reservationKey);
      var0.getBlackboard().set("safehouse.food.plan", var2);
      var0.getTaskRunner().reset(var0);
      clearMealRequest(var0);
      var0.getBlackboard().set("safehouse.food.cooldown", 0.0F);
      setTask(var0, "FOOD_FETCH");
      if (!queuePlanMove(var0, var2, var2.sourcePoint, SafehouseFoodSystem.Step.MOVE_SOURCE)) {
         abandonPlan(var0, var2, "move queue unavailable");
      }
   }

   private static boolean tickPlan(IsoNPC var0, SafehouseFoodSystem.FoodPlan var1) {
      if (var1 == null) {
         return false;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.storage);
         ItemContainer var3 = var1.sourceContainer;
         if (var1.food != null && var1.food.getContainer() == var0.getInventory()) {
            finishPlan(var0);
            return true;
         } else if (var2 == null || var3 == null || var1.food == null || var1.food.getContainer() != var3 || !containsContainerTree(var2, var3, 0)) {
            abandonPlan(var0, var1, "food unavailable");
            return false;
         } else if (isAtPoint(var0, var1.sourcePoint)) {
            var1.clearStep(SafehouseFoodSystem.Step.MOVE_SOURCE);
            if (!NPCContainerAccess.canReachContainer(var0, var3)) {
               NPCMoveTargets.Point var4 = NPCContainerAccess.bestContainerInteractionPoint(var0, var3);
               if (var4 == null) {
                  abandonPlan(var0, var1, "food storage blocked");
                  return false;
               } else {
                  var1.sourcePoint = var4;
                  var0.getTaskRunner().reset(var0);
                  if (!queuePlanMove(var0, var1, var4, SafehouseFoodSystem.Step.MOVE_SOURCE)) {
                     abandonPlan(var0, var1, "food access unavailable");
                     return false;
                  } else {
                     setTask(var0, "FOOD_FETCH");
                     return true;
                  }
               }
            } else if (var1.stepFailed(SafehouseFoodSystem.Step.TAKE, 2, var0)) {
               abandonPlan(var0, var1, "take food failed");
               return false;
            } else if (!ensureTakeTransfer(var0, var1, var3)) {
               abandonPlan(var0, var1, "take food unavailable");
               return false;
            } else {
               setTask(var0, "FOOD_TAKE");
               return true;
            }
         } else if (var1.stepFailed(SafehouseFoodSystem.Step.MOVE_SOURCE, 2, var0)) {
            abandonPlan(var0, var1, "move to food failed");
            return false;
         } else if (!queuePlanMove(var0, var1, var1.sourcePoint, SafehouseFoodSystem.Step.MOVE_SOURCE)) {
            abandonPlan(var0, var1, "move to food unavailable");
            return false;
         } else {
            setTask(var0, "FOOD_FETCH");
            return true;
         }
      }
   }

   private static boolean tickCookPlan(IsoNPC var0, SafehouseFoodSystem.CookPlan var1) {
      if (var1 == null) {
         return false;
      } else {
         ItemContainer var2 = SafehouseStorageAccess.resolveStorage(var1.sourceStorage);
         ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var1.stationStorage);
         if (var2 == null || var3 == null || var1.entries.isEmpty()) {
            abandonCookPlan(var0, var1, "cook storage unavailable");
            return false;
         } else if (var1.phase != SafehouseFoodSystem.CookPhase.WAIT_STATION && !turnOffStationIfOwned(var1)) {
            abandonCookPlan(var0, var1, "cooking station could not be turned off");
            return false;
         } else {
            if (var1.paused) {
               var1.resumeAfterInterruption();
               DebugLog.log("[NPCFW] Direct cook plan resumed: " + var1.debugKey());
            }

            var1.refresh(var0, var2, var3);
            if (var1.ruined && !var1.failureReported) {
               GibberishBridge.emit(var0, "cook.failed");
               var1.failureReported = true;
            }

            if (!var1.hasOpenEntries()) {
               finishCookPlan(var0, var1);
               return true;
            } else {
               switch (var1.phase) {
                  case FETCH:
                     return tickCookFetch(var0, var1);
                  case LOAD_STATION:
                     return tickCookLoadStation(var0, var1, var3);
                  case WAIT_STATION:
                     return tickCookStation(var0, var1, var2, var3);
                  case UNLOAD_STATION:
                     return tickCookUnloadStation(var0, var1, var3);
                  case STORE_READY:
                     return tickCookStoreReady(var0, var1, var2);
                  default:
                     finishCookPlan(var0, var1);
                     return true;
               }
            }
         }
      }
   }

   private static boolean tickCookFetch(IsoNPC var0, SafehouseFoodSystem.CookPlan var1) {
      SafehouseFoodSystem.CookEntry var2 = var1.nextSourceEntry();
      if (var2 == null) {
         var1.phase = SafehouseFoodSystem.CookPhase.LOAD_STATION;
         var1.clearStep(SafehouseFoodSystem.CookStep.TAKE_SOURCE);
         return true;
      } else {
         ItemContainer var3 = var2.sourceContainer;
         ItemContainer var4 = SafehouseStorageAccess.resolveStorage(var1.sourceStorage);
         if (var3 == null || var4 == null || !containsContainerTree(var4, var3, 0)) {
            var2.skipped = true;
            var1.clearStep(SafehouseFoodSystem.CookStep.TAKE_SOURCE);
            return true;
         } else if (isAtPoint(var0, var1.sourcePoint)) {
            var1.clearStep(SafehouseFoodSystem.CookStep.MOVE_SOURCE);
            if (!NPCContainerAccess.canReachContainer(var0, var3)) {
               NPCMoveTargets.Point var5 = NPCContainerAccess.bestContainerInteractionPoint(var0, var3);
               if (var5 == null) {
                  abandonCookPlan(var0, var1, "cook source blocked");
                  return false;
               } else {
                  var1.sourcePoint = var5;
                  var1.returnPoint = var5;
                  var1.returnStorage = var1.sourceStorage;
                  var0.getTaskRunner().reset(var0);
                  if (!queueCookMove(var0, var1, var5, SafehouseFoodSystem.CookStep.MOVE_SOURCE)) {
                     abandonCookPlan(var0, var1, "cook source access unavailable");
                     return false;
                  } else {
                     setTask(var0, "COOK_FETCH");
                     return true;
                  }
               }
            } else {
               var1.activeEntry = var2;
               if (var1.stepFailed(SafehouseFoodSystem.CookStep.TAKE_SOURCE, 2, var0)) {
                  var2.skipped = true;
                  var1.clearStep(SafehouseFoodSystem.CookStep.TAKE_SOURCE);
                  return true;
               } else if (!ensureCookTakeTransfer(var0, var1, var2, var3, SafehouseFoodSystem.CookStep.TAKE_SOURCE)) {
                  var2.skipped = true;
                  var1.clearStep(SafehouseFoodSystem.CookStep.TAKE_SOURCE);
                  return true;
               } else {
                  setTask(var0, "COOK_TAKE " + var1.inventoryLoadedCount(var0) + "/" + var1.entries.size());
                  return true;
               }
            }
         } else if (var1.stepFailed(SafehouseFoodSystem.CookStep.MOVE_SOURCE, 2, var0)) {
            abandonCookPlan(var0, var1, "move to cook source failed");
            return false;
         } else if (!queueCookMove(var0, var1, var1.sourcePoint, SafehouseFoodSystem.CookStep.MOVE_SOURCE)) {
            abandonCookPlan(var0, var1, "move to cook source unavailable");
            return false;
         } else {
            setTask(var0, "COOK_FETCH " + var1.readyOrCompletedCount() + "/" + var1.entries.size());
            return true;
         }
      }
   }

   private static boolean tickCookLoadStation(IsoNPC var0, SafehouseFoodSystem.CookPlan var1, ItemContainer var2) {
      if (!hasForeignCookingFood(var2, var1) && CookingStationSafety.claim(var2, var0)) {
         SafehouseFoodSystem.CookEntry var3 = var1.nextInventoryEntry(var0, false);
         if (var3 == null) {
            var1.phase = var1.hasStationEntries(var2) ? SafehouseFoodSystem.CookPhase.WAIT_STATION : SafehouseFoodSystem.CookPhase.STORE_READY;
            var1.clearStep(SafehouseFoodSystem.CookStep.STORE_STATION);
            return true;
         } else if (isAtPoint(var0, var1.stationPoint)) {
            var1.clearStep(SafehouseFoodSystem.CookStep.MOVE_STATION);
            if (!NPCContainerAccess.canReachContainer(var0, var2)) {
               NPCMoveTargets.Point var4 = SafehouseStorageAccess.storagePoint(var0, var1.stationStorage);
               if (var4 == null) {
                  abandonCookPlan(var0, var1, "cooking station blocked");
                  return false;
               } else {
                  var1.stationPoint = var4;
                  var0.getTaskRunner().reset(var0);
                  if (!queueCookMove(var0, var1, var4, SafehouseFoodSystem.CookStep.MOVE_STATION)) {
                     abandonCookPlan(var0, var1, "cooking station access unavailable");
                     return false;
                  } else {
                     setTask(var0, "COOK_LOAD");
                     return true;
                  }
               }
            } else {
               var1.activeEntry = var3;
               if (!isCookingStationContainer(var2)) {
                  abandonCookPlan(
                     var0,
                     var1,
                     "cooking station assignment is not a valid station for "
                        + itemIdentityKey(var3.food)
                        + "; "
                        + describeStationCapacity(var2, var3.food, var0)
                  );
                  return false;
               } else if (var1.stepFailed(SafehouseFoodSystem.CookStep.STORE_STATION, 2, var0)) {
                  abandonCookPlan(
                     var0,
                     var1,
                     "store food in cooking station failed for " + itemIdentityKey(var3.food) + "; " + describeStationCapacity(var2, var3.food, var0)
                  );
                  return false;
               } else if (!ensureCookStoreTransfer(var0, var1, var3, var2, SafehouseFoodSystem.CookStep.STORE_STATION)) {
                  abandonCookPlan(
                     var0,
                     var1,
                     "store food in cooking station unavailable for " + itemIdentityKey(var3.food) + "; " + describeStationCapacity(var2, var3.food, var0)
                  );
                  return false;
               } else {
                  setTask(var0, "COOK_LOAD " + var1.stationLoadedCount(var2) + "/" + var1.entries.size());
                  return true;
               }
            }
         } else if (var1.stepFailed(SafehouseFoodSystem.CookStep.MOVE_STATION, 2, var0)) {
            abandonCookPlan(var0, var1, "move to cooking station failed");
            return false;
         } else if (!queueCookMove(var0, var1, var1.stationPoint, SafehouseFoodSystem.CookStep.MOVE_STATION)) {
            abandonCookPlan(var0, var1, "move to cooking station unavailable");
            return false;
         } else {
            setTask(var0, "COOK_LOAD " + var1.stationLoadedCount(var2) + "/" + var1.entries.size());
            return true;
         }
      } else {
         abandonCookPlan(var0, var1, "cooking station is owned by another job");
         return false;
      }
   }

   private static boolean tickCookStation(IsoNPC var0, SafehouseFoodSystem.CookPlan var1, ItemContainer var2, ItemContainer var3) {
      long var4 = System.currentTimeMillis();
      if (var4 - var1.stationLastCheckMs > 2000L) {
         var1.stationLastProgressMs = 0L;
      }

      var1.stationLastCheckMs = var4;

      try {
         var3.addItemsToProcessItems();
      } catch (Throwable var7) {
      }

      var1.refresh(var0, var2, var3);
      if (hasUnsafeCookingFood(var3, var1)) {
         abandonCookPlan(var0, var1, "cooking station food became unsafe");
         return false;
      } else if (var1.nextReadyStationEntry(var3) != null) {
         if (!turnOffStationIfOwned(var1)) {
            abandonCookPlan(var0, var1, "cooking station could not be turned off");
            return false;
         } else {
            reportCookReady(var0, var1);
            var0.getTaskRunner().reset(var0);
            var1.phase = SafehouseFoodSystem.CookPhase.UNLOAD_STATION;
            var1.clearStep(SafehouseFoodSystem.CookStep.MOVE_STATION);
            setTask(var0, "COOK_UNLOAD " + var1.readyStationCount(var3) + "/" + var1.stationLoadedCount(var3));
            return true;
         }
      } else if (var1.hasStationEntries(var3)) {
         if (!ensureStationActive(var1, var3)) {
            abandonCookPlan(var0, var1, "cooking station was stopped or could not start");
            return false;
         } else {
            float var6 = cookStationProgress(var3, var1);
            if (var1.stationLastProgressMs != 0L && !(var6 > var1.stationProgress + 0.001F)) {
               if (var4 - var1.stationLastProgressMs >= 45000L) {
                  abandonCookPlan(var0, var1, "cooking station stopped heating");
                  return false;
               }
            } else {
               var1.stationProgress = var6;
               var1.stationLastProgressMs = var4;
            }

            setTask(var0, "COOK_WAIT " + var1.readyStationCount(var3) + "/" + var1.stationLoadedCount(var3));
            return true;
         }
      } else if (!turnOffStationIfOwned(var1)) {
         abandonCookPlan(var0, var1, "cooking station could not be turned off");
         return false;
      } else {
         var0.getTaskRunner().reset(var0);
         var1.phase = SafehouseFoodSystem.CookPhase.STORE_READY;
         if (!activeCookRequestRequiresDelivery(var0)) {
            reportCookReturning(var0, var1);
         }

         var1.clearStep(SafehouseFoodSystem.CookStep.MOVE_STATION);
         setTask(var0, "COOK_STORE " + var1.completedCount() + "/" + var1.entries.size());
         return true;
      }
   }

   private static boolean tickCookUnloadStation(IsoNPC var0, SafehouseFoodSystem.CookPlan var1, ItemContainer var2) {
      SafehouseFoodSystem.CookEntry var3 = var1.nextReadyStationEntry(var2);
      if (var3 == null) {
         var1.phase = var1.hasStationEntries(var2) ? SafehouseFoodSystem.CookPhase.WAIT_STATION : SafehouseFoodSystem.CookPhase.STORE_READY;
         if (var1.phase == SafehouseFoodSystem.CookPhase.STORE_READY && !activeCookRequestRequiresDelivery(var0)) {
            reportCookReturning(var0, var1);
         }

         var1.clearStep(SafehouseFoodSystem.CookStep.TAKE_STATION);
         return true;
      } else if (!isAtPoint(var0, var1.stationPoint)) {
         if (var1.stepFailed(SafehouseFoodSystem.CookStep.MOVE_STATION, 2, var0)) {
            abandonCookPlan(var0, var1, "move to ready meal failed");
            return false;
         } else if (!queueCookMove(var0, var1, var1.stationPoint, SafehouseFoodSystem.CookStep.MOVE_STATION)) {
            abandonCookPlan(var0, var1, "move to ready meal unavailable");
            return false;
         } else {
            setTask(var0, "COOK_UNLOAD " + var1.readyOrCompletedCount() + "/" + var1.entries.size());
            return true;
         }
      } else {
         var1.clearStep(SafehouseFoodSystem.CookStep.MOVE_STATION);
         if (!NPCContainerAccess.canReachContainer(var0, var2)) {
            NPCMoveTargets.Point var4 = SafehouseStorageAccess.storagePoint(var0, var1.stationStorage);
            if (var4 == null) {
               abandonCookPlan(var0, var1, "ready meal blocked");
               return false;
            } else {
               var1.stationPoint = var4;
               var0.getTaskRunner().reset(var0);
               if (!queueCookMove(var0, var1, var4, SafehouseFoodSystem.CookStep.MOVE_STATION)) {
                  abandonCookPlan(var0, var1, "ready meal access unavailable");
                  return false;
               } else {
                  setTask(var0, "COOK_UNLOAD");
                  return true;
               }
            }
         } else {
            var1.activeEntry = var3;
            if (!var0.getInventory().hasRoomFor(var0, var3.food)) {
               setTask(var0, "COOK_RETURN_BLOCKED");
               return true;
            } else if (var1.stepFailed(SafehouseFoodSystem.CookStep.TAKE_STATION, 2, var0)) {
               var3.skipped = true;
               var1.clearStep(SafehouseFoodSystem.CookStep.TAKE_STATION);
               return true;
            } else if (!ensureCookTakeTransfer(var0, var1, var3, var2, SafehouseFoodSystem.CookStep.TAKE_STATION)) {
               var3.skipped = true;
               var1.clearStep(SafehouseFoodSystem.CookStep.TAKE_STATION);
               return true;
            } else {
               setTask(var0, "COOK_UNLOAD " + var1.readyOrCompletedCount() + "/" + var1.entries.size());
               return true;
            }
         }
      }
   }

   private static boolean tickCookStoreReady(IsoNPC var0, SafehouseFoodSystem.CookPlan var1, ItemContainer var2) {
      SafehouseFoodSystem.CookEntry var3 = var1.nextInventoryEntry(var0, true);
      if (var3 == null) {
         finishCookPlan(var0, var1);
         return true;
      } else {
         SafehouseFoodSystem.ActiveCookRequest var4 = ACTIVE_COOK_REQUESTS.get(ownerKey(var0));
         if (var4 != null && var4.requiresDelivery() && !var3.skipped && var3.isReady()) {
            var3.completed = true;
            finishCookPlan(var0, var1);
            return true;
         } else {
            FactionBase.StorageAssignment var5 = findFoodDestination(var3.food, var0, var1.returnPoint);
            ItemContainer var6 = SafehouseStorageAccess.resolveStorage(var5);
            NPCMoveTargets.Point var7 = SafehouseStorageAccess.storagePoint(var0, var5);
            if (var6 != null && var7 != null) {
               var1.returnStorage = var5;
               var1.returnPoint = var7;
               if (isAtPoint(var0, var1.returnPoint)) {
                  var1.clearStep(SafehouseFoodSystem.CookStep.MOVE_RETURN);
                  if (!NPCContainerAccess.canReachContainer(var0, var6)) {
                     NPCMoveTargets.Point var8 = SafehouseStorageAccess.storagePoint(var0, var5);
                     if (var8 == null) {
                        abandonCookPlan(var0, var1, "food storage blocked");
                        return false;
                     } else {
                        var1.returnPoint = var8;
                        var0.getTaskRunner().reset(var0);
                        if (!queueCookMove(var0, var1, var8, SafehouseFoodSystem.CookStep.MOVE_RETURN)) {
                           abandonCookPlan(var0, var1, "food storage access unavailable");
                           return false;
                        } else {
                           setTask(var0, "COOK_STORE");
                           return true;
                        }
                     }
                  } else {
                     var1.activeEntry = var3;
                     if (!SafehouseStorageAccess.storageCanAccept(var6, var3.food, var0)) {
                        var3.skipped = true;
                        return true;
                     } else if (var1.stepFailed(SafehouseFoodSystem.CookStep.STORE_READY, 2, var0)) {
                        var3.skipped = true;
                        var1.clearStep(SafehouseFoodSystem.CookStep.STORE_READY);
                        return true;
                     } else if (!ensureCookStoreTransfer(var0, var1, var3, var6, SafehouseFoodSystem.CookStep.STORE_READY)) {
                        var3.skipped = true;
                        var1.clearStep(SafehouseFoodSystem.CookStep.STORE_READY);
                        return true;
                     } else {
                        setTask(var0, "COOK_STORE " + var1.completedCount() + "/" + var1.entries.size());
                        return true;
                     }
                  }
               } else if (var1.stepFailed(SafehouseFoodSystem.CookStep.MOVE_RETURN, 2, var0)) {
                  abandonCookPlan(var0, var1, "move to food storage failed");
                  return false;
               } else if (!queueCookMove(var0, var1, var1.returnPoint, SafehouseFoodSystem.CookStep.MOVE_RETURN)) {
                  abandonCookPlan(var0, var1, "move to food storage unavailable");
                  return false;
               } else {
                  setTask(var0, "COOK_STORE " + var1.completedCount() + "/" + var1.entries.size());
                  return true;
               }
            } else {
               setTask(var0, "COOK_RETURN_BLOCKED");
               return true;
            }
         }
      }
   }

   private static boolean activeCookRequestRequiresDelivery(IsoNPC var0) {
      SafehouseFoodSystem.ActiveCookRequest var1 = var0 != null ? ACTIVE_COOK_REQUESTS.get(ownerKey(var0)) : null;
      return var1 != null && var1.requiresDelivery();
   }

   private static void finishPlan(IsoNPC var0) {
      SafehouseFoodSystem.FoodPlan var1 = currentPlan(var0);
      if (var1 != null && var1.food != null && var1.food.getContainer() == var0.getInventory()) {
         markSharedMeal(var1.food);
      }

      clearPlan(var0);
      var0.getBlackboard().set("safehouse.food.cooldown", 0.5F);
      SelfCareCoordinator.wakeForInventoryFood(var0);
      setTask(var0, "FOOD_EAT");
   }

   private static boolean ensureTakeTransfer(IsoNPC var0, SafehouseFoodSystem.FoodPlan var1, ItemContainer var2) {
      if (hasRunnableTask(var0)) {
         return true;
      } else if (var2 != null && var1 != null && var1.food != null) {
         if (!var0.getInventory().hasRoomFor(var0, var1.food)) {
            return false;
         } else {
            NPCTask var3 = NPCItemTransferExecutor.takeFromContainer(var1.food, var2);
            var0.getTaskRunner().addTask(var0, tagTask(var3, "SafehouseFood"));
            var1.markStep(SafehouseFoodSystem.Step.TAKE);
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean ensureCookTakeTransfer(
      IsoNPC var0, SafehouseFoodSystem.CookPlan var1, SafehouseFoodSystem.CookEntry var2, ItemContainer var3, SafehouseFoodSystem.CookStep var4
   ) {
      if (hasRunnableTask(var0)) {
         return true;
      } else if (var3 != null && var1 != null && var2 != null && var2.food != null) {
         if (!var0.getInventory().hasRoomFor(var0, var2.food)) {
            return false;
         } else {
            NPCTask var5 = NPCItemTransferExecutor.takeFromContainer(var2.food, var3);
            var0.getTaskRunner().addTask(var0, tagTask(var5, "SafehouseFood"));
            var1.markStep(var4);
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean ensureCookStoreTransfer(
      IsoNPC var0, SafehouseFoodSystem.CookPlan var1, SafehouseFoodSystem.CookEntry var2, ItemContainer var3, SafehouseFoodSystem.CookStep var4
   ) {
      if (hasRunnableTask(var0)) {
         return true;
      } else if (var3 != null && var1 != null && var2 != null && var2.food != null) {
         if (var2.food.getContainer() != var0.getInventory()) {
            return false;
         } else {
            boolean var5 = var4 == SafehouseFoodSystem.CookStep.STORE_STATION;
            if (var5 && !canLoadCookingStation(var3, var2.food, var0)) {
               return false;
            } else if (!var5 && !SafehouseStorageAccess.storageCanAccept(var3, var2.food, var0)) {
               return false;
            } else {
               NPCTask var6 = var5 ? NPCItemTransferExecutor.storeInCookingStation(var2.food, var3) : NPCItemTransferExecutor.storeInContainer(var2.food, var3);
               if (!var5) {
                  NPCItemTransferExecutor.requireAssignedStorage(var6);
               }

               var0.getTaskRunner().addTask(var0, tagTask(var6, "SafehouseFood"));
               var1.markStep(var4);
               return true;
            }
         }
      } else {
         return false;
      }
   }

   private static SafehouseFoodSystem.CookPlan findCookPlan(IsoNPC var0, FactionBase var1, int var2, long var3) {
      if (var0 != null && var1 != null) {
         int var5 = desiredCookBatchSize(var1, var2, var3);
         if (var5 <= 0) {
            return null;
         } else {
            SafehouseFoodSystem.CookPlan var6 = null;
            float var7 = Float.MAX_VALUE;

            for (FactionBase.StorageAssignment var9 : var1.storageAssignments) {
               if (isFoodStorage(var9)) {
                  ItemContainer var10 = SafehouseStorageAccess.resolveStorage(var9);
                  if (var10 != null && var10.getItems() != null && !var10.getItems().isEmpty()) {
                     NPCMoveTargets.Point var11 = SafehouseStorageAccess.storagePoint(var0, var9);
                     if (var11 != null) {
                        for (InventoryItem var13 : containerTreeItems(var10)) {
                           if (var13 instanceof Food) {
                              Food var14 = (Food)var13;
                              if (var14.getContainer() != null) {
                                 SafehouseFoodSystem.FoodCategory var15 = classifyFood(var14);
                                 if (needsCookingWork(var15)) {
                                    String var16 = foodItemKey(var9, var14);
                                    if (!isReservedByOther(var0, var16, var3)) {
                                       SafehouseFoodSystem.StationCandidate var17 = findBestStation(var1, var0, var14, var11);
                                       if (var17 != null) {
                                          float var18 = cookRouteScore(var0, var11, var17.point) + cookCategoryBias(var15);
                                          if (var18 < var7) {
                                             var7 = var18;
                                             var6 = new SafehouseFoodSystem.CookPlan(var9, var17.storage, var11, var17.point);
                                             addCookBatchEntries(var6, var10, var17.storage, var0, var5, var3);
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

            return var6;
         }
      } else {
         return null;
      }
   }

   private static boolean recoverInterruptedCooking(IsoNPC var0, FactionBase var1, long var2) {
      String var4 = var0 != null && var0.getNPCData() != null ? var0.getNPCData().currentSafehouseTask : "";
      NPCDirectOrderState var5 = var0 != null && var0.getNPCData() != null ? var0.getNPCData().directOrder : null;
      boolean var6 = var5 != null && var5.adapterStarted && var5.proposal != null && var5.proposal.type == LLMActionProposal.Type.COOK;
      if (var1 == null) {
         return false;
      } else if (var2 < var0.getBlackboard().getLong("food.cookRecoveryCheck", 0L)) {
         return false;
      } else {
         var0.getBlackboard().set("food.cookRecoveryCheck", var2 + 1000L);
         boolean var7 = isCookingRecoveryTask(var4) || var6;
         SafehouseFoodSystem.CookPlan var8 = null;
         float var9 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var11 : var1.storageAssignments) {
            if (SafehouseStorageAccess.hasRole(var11, "COOKING")) {
               ItemContainer var12 = SafehouseStorageAccess.resolveStorage(var11);
               if (var12 != null
                  && CookingStationSafety.availableTo(var12, var0)
                  && (var7 || CookingStationSafety.hasUnfinishedWork(var12))
                  && CookingStationSafety.turnOff(var12)) {
                  if (var12 != null && var12.getParent() instanceof IsoStove && ((IsoStove)var12.getParent()).isMicrowave()) {
                     CookingStationSafety.turnOff(var12);
                  } else {
                     NPCMoveTargets.Point var13 = SafehouseStorageAccess.storagePoint(var0, var11);
                     if (isCookingStationContainer(var12) && var13 != null && var12.getItems() != null && !var12.getItems().isEmpty()) {
                        SafehouseFoodSystem.CookPlan var14 = null;
                        boolean var15 = false;

                        for (InventoryItem var17 : new ArrayList<>(var12.getItems())) {
                           if (var17 instanceof Food) {
                              Food var18 = (Food)var17;
                              SafehouseFoodSystem.FoodCategory var19 = var18.isCooked() ? SafehouseFoodSystem.FoodCategory.RAW_INGREDIENT : classifyFood(var18);
                              if (var18.isCooked() || var18.isBurnt() || needsCookingWork(var19) || CookingStationSafety.hasUnfinishedWork(var12)) {
                                 String var20 = foodItemKey(var11, var18);
                                 if (!isReservedByOther(var0, var20, var2)) {
                                    if (var14 == null) {
                                       FactionBase.StorageAssignment var21 = findFoodDestination(var18, var0, var13);
                                       NPCMoveTargets.Point var22 = SafehouseStorageAccess.storagePoint(var0, var21);
                                       boolean var23 = var21 == null || var22 == null || CookingStationSafety.wasStopped(var12);
                                       if (var21 == null || var22 == null) {
                                          var21 = var11;
                                          var22 = var13;
                                       }

                                       var14 = new SafehouseFoodSystem.CookPlan(var21, var11, var22, var13);
                                       var14.cleanupOnly = var23;
                                       var14.checkedStationInitialState = true;
                                       var14.stationWasActive = false;
                                    }

                                    SafehouseFoodSystem.CookEntry var25 = new SafehouseFoodSystem.CookEntry(var12, var18, var19, var20);
                                    var25.loadedStation = true;
                                    var14.entries.add(var25);
                                    var14.cleanupOnly = var14.cleanupOnly | isUnsafeCookResult(var18);
                                    var15 |= var25.isReady();
                                 }
                              }
                           }
                        }

                        if (var14 != null && !var14.entries.isEmpty()) {
                           var14.phase = !var14.cleanupOnly && !var15
                              ? SafehouseFoodSystem.CookPhase.WAIT_STATION
                              : SafehouseFoodSystem.CookPhase.UNLOAD_STATION;
                           float var24 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var13.x, var13.y);
                           if (var24 < var9) {
                              var8 = var14;
                              var9 = var24;
                           }
                        }
                     }
                  }
               }
            }
         }

         if (var8 == null || !reserveCookPlan(var0, var8, var2)) {
            setTask(var0, "COOK_IDLE");
            return false;
         } else if (!CookingStationSafety.claim(SafehouseStorageAccess.resolveStorage(var8.stationStorage), var0)) {
            releaseReservation(var0, var8);
            return false;
         } else {
            var0.getTaskRunner().reset(var0);
            var0.getBlackboard().set("safehouse.food.cookPlan", var8);
            var0.getBlackboard().set("safehouse.food.cooldown", 0.0F);
            setTask(var0, var8.phase == SafehouseFoodSystem.CookPhase.UNLOAD_STATION ? "COOK_UNLOAD" : "COOK_WAIT");
            DebugLog.log("[NPCFW] Recovered interrupted cooking after load: " + var8.debugKey());
            return true;
         }
      }
   }

   private static boolean isCookingRecoveryTask(String var0) {
      return var0 == null
         ? false
         : var0.startsWith("COOK_RECIPE")
            || var0.startsWith("COOK_DIRECT")
            || var0.startsWith("COOK_FETCH")
            || var0.startsWith("COOK_TAKE")
            || var0.startsWith("COOK_LOAD")
            || var0.startsWith("COOK_WAIT")
            || var0.startsWith("COOK_UNLOAD")
            || var0.startsWith("COOK_STORE")
            || var0.startsWith("COOK_STOCK_PANTRY");
   }

   private static SafehouseFoodSystem.CookPlan findCookPlanByItemType(IsoNPC var0, FactionBase var1, String var2, long var3) {
      if (var0 != null && var1 != null && var2 != null && !var2.trim().isEmpty()) {
         String var5 = safeLower(var2.trim());
         SafehouseFoodSystem.CookPlan var6 = null;
         float var7 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var9 : var1.storageAssignments) {
            if (isFoodStorage(var9)) {
               ItemContainer var10 = SafehouseStorageAccess.resolveStorage(var9);
               if (var10 != null && var10.getItems() != null && !var10.getItems().isEmpty()) {
                  NPCMoveTargets.Point var11 = SafehouseStorageAccess.storagePoint(var0, var9);
                  if (var11 != null) {
                     for (InventoryItem var13 : containerTreeItems(var10)) {
                        if (var13 instanceof Food) {
                           Food var14 = (Food)var13;
                           if (var14.getContainer() != null && var5.equals(safeLower(var14.getFullType()))) {
                              SafehouseFoodSystem.FoodCategory var15 = classifyFood(var14);
                              if (needsCookingWork(var15)) {
                                 String var16 = foodItemKey(var9, var14);
                                 if (!isReservedByOther(var0, var16, var3)) {
                                    SafehouseFoodSystem.StationCandidate var17 = findBestStation(var1, var0, var14, var11);
                                    if (var17 != null) {
                                       float var18 = cookRouteScore(var0, var11, var17.point) + cookCategoryBias(var15);
                                       if (var18 < var7) {
                                          SafehouseFoodSystem.CookPlan var19 = new SafehouseFoodSystem.CookPlan(var9, var17.storage, var11, var17.point);
                                          var19.entries.add(new SafehouseFoodSystem.CookEntry(var14.getContainer(), var14, var15, var16));
                                          var6 = var19;
                                          var7 = var18;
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

         return var6;
      } else {
         return null;
      }
   }

   private static int desiredCookBatchSize(FactionBase var0, int var1, long var2) {
      int var4 = Math.min(5, Math.max(1, var1 + 1));
      int var5 = readyMealCount(var0, var2);
      return Math.max(0, var4 - var5);
   }

   private static int readyMealCount(FactionBase var0, long var1) {
      if (var0 == null) {
         return 0;
      } else {
         int var3 = 0;

         for (FactionBase.StorageAssignment var5 : var0.storageAssignments) {
            if (isFoodStorage(var5)) {
               ItemContainer var6 = SafehouseStorageAccess.resolveStorage(var5);
               if (var6 != null && var6.getItems() != null) {
                  for (InventoryItem var8 : containerTreeItems(var6)) {
                     if (var8 instanceof Food) {
                        Food var9 = (Food)var8;
                        if (var9.getContainer() != null
                           && !isReservedByOther(null, foodItemKey(var5, var9), var1)
                           && hasHungerRelief(var9)
                           && classifyFood(var9) == SafehouseFoodSystem.FoodCategory.READY_MEAL) {
                           var3++;
                        }
                     }
                  }
               }
            }
         }

         return var3;
      }
   }

   private static boolean foodSupplyIsLow(IsoNPC var0, FactionBase var1, long var2) {
      try {
         CookingContextSnapshot var4 = RECIPE_COOKING.snapshot(var0, var1, var2);
         return var4.foodStorageCount <= 2;
      } catch (Throwable var5) {
         return false;
      }
   }

   private static void addCookBatchEntries(
      SafehouseFoodSystem.CookPlan var0, ItemContainer var1, FactionBase.StorageAssignment var2, IsoNPC var3, int var4, long var5
   ) {
      if (var0 != null && var1 != null && var1.getItems() != null && var4 > 0) {
         ItemContainer var7 = SafehouseStorageAccess.resolveStorage(var2);
         if (var7 != null) {
            while (var0.entries.size() < var4) {
               SafehouseFoodSystem.CookEntry var8 = null;
               float var9 = Float.MAX_VALUE;

               for (InventoryItem var11 : containerTreeItems(var1)) {
                  if (var11 instanceof Food) {
                     Food var12 = (Food)var11;
                     if (var12.getContainer() != null && !var0.contains(var12)) {
                        SafehouseFoodSystem.FoodCategory var13 = classifyFood(var12);
                        if (needsCookingWork(var13)) {
                           String var14 = foodItemKey(var0.sourceStorage, var12);
                           if (!isReservedByOther(var3, var14, var5) && isCookingStationContainer(var7)) {
                              float var15 = cookCategoryBias(var13) + Math.max(0.0F, -var12.getHungerChange());
                              if (var15 < var9) {
                                 var9 = var15;
                                 var8 = new SafehouseFoodSystem.CookEntry(var12.getContainer(), var12, var13, var14);
                              }
                           }
                        }
                     }
                  }
               }

               if (var8 == null) {
                  break;
               }

               var0.entries.add(var8);
            }
         }
      }
   }

   private static SafehouseFoodSystem.StationCandidate findBestStation(FactionBase var0, IsoNPC var1, Food var2, NPCMoveTargets.Point var3) {
      SafehouseFoodSystem.StationCandidate var4 = null;
      float var5 = Float.MAX_VALUE;
      if (var0 != null && var2 != null) {
         for (FactionBase.StorageAssignment var7 : var0.storageAssignments) {
            if (SafehouseStorageAccess.hasRole(var7, "COOKING")) {
               ItemContainer var8 = SafehouseStorageAccess.resolveStorage(var7);
               if (canLoadCookingStation(var8, var2, var1) && !hasForeignCookingFood(var8, null)) {
                  NPCMoveTargets.Point var9 = SafehouseStorageAccess.storagePoint(var1, var7);
                  if (var9 != null) {
                     float var10 = var3 != null
                        ? NPCMoveTargets.distanceSq(var3.x, var3.y, var9.x, var9.y)
                        : NPCMoveTargets.distanceSq(var1.getX(), var1.getY(), var9.x, var9.y);
                     if (var3 != null && var3.z != var9.z) {
                        var10 += 64.0F * Math.abs(var3.z - var9.z);
                     }

                     if (var10 < var5) {
                        var5 = var10;
                        var4 = new SafehouseFoodSystem.StationCandidate(var7, var9);
                     }
                  }
               }
            }
         }

         return var4;
      } else {
         return null;
      }
   }

   private static boolean isCookingStationContainer(ItemContainer var0) {
      return CookingStationSafety.isCookingStation(var0);
   }

   private static boolean canLoadCookingStation(ItemContainer var0, InventoryItem var1, IsoNPC var2) {
      if (var0 != null && var1 != null && CookingStationSafety.canStart(var0)) {
         try {
            if (!var0.isItemAllowed(var1)) {
               return false;
            }
         } catch (Throwable var4) {
         }

         return true;
      } else {
         return false;
      }
   }

   private static boolean hasForeignCookingFood(ItemContainer var0, SafehouseFoodSystem.CookPlan var1) {
      if (var0 != null && var0.getItems() != null) {
         for (InventoryItem var3 : var0.getItems()) {
            if (var3 instanceof Food && (var1 == null || !var1.contains((Food)var3))) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean hasUnsafeCookingFood(ItemContainer var0, SafehouseFoodSystem.CookPlan var1) {
      if (var0 != null && var0.getItems() != null && var1 != null) {
         for (InventoryItem var3 : var0.getItems()) {
            if (var3 instanceof Food && var1.contains((Food)var3) && isUnsafeCookResult((Food)var3)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static float cookStationProgress(ItemContainer var0, SafehouseFoodSystem.CookPlan var1) {
      float var2 = 0.0F;

      for (SafehouseFoodSystem.CookEntry var4 : var1.entries) {
         if (var4 != null && var4.food != null && var4.food.getContainer() == var0) {
            var2 += Math.max(0.0F, var4.food.getHeat());
            var2 += Math.max(0.0F, var4.food.getCookingTime());
            var2 -= Math.max(0.0F, var4.food.getFreezingTime());
         }
      }

      return var2;
   }

   private static String describeStationCapacity(ItemContainer var0, InventoryItem var1, IsoNPC var2) {
      if (var0 == null) {
         return "station=null";
      } else {
         boolean var3 = false;
         boolean var4 = true;

         try {
            var3 = var0.hasRoomFor(var2, var1);
         } catch (Throwable var8) {
         }

         try {
            var4 = var1 == null || var0.isItemAllowed(var1);
         } catch (Throwable var9) {
         }

         String var5 = "unknown";

         try {
            IsoObject var6 = var0.getParent();
            if (var6 != null) {
               var5 = safeLower(var6.getName()) + "/" + safeLower(var6.getSpriteName());
            }
         } catch (Throwable var7) {
         }

         return "stationHasRoom=" + var3 + " stationAllowsItem=" + var4 + " parent=" + var5;
      }
   }

   private static SafehouseFoodSystem.FoodCandidate findBestFood(FactionBase var0, IsoNPC var1, float var2, boolean var3, boolean var4, long var5) {
      SafehouseFoodSystem.FoodCandidate var7 = null;
      float var8 = Float.MAX_VALUE;
      float var9 = Math.max(0.03F, var2 - 0.05F);

      for (FactionBase.StorageAssignment var11 : var0.storageAssignments) {
         if (isFoodStorage(var11)) {
            ItemContainer var12 = SafehouseStorageAccess.resolveStorage(var11);
            if (var12 != null && var12.getItems() != null && !var12.getItems().isEmpty()) {
               NPCMoveTargets.Point var13 = SafehouseStorageAccess.storagePoint(var1, var11);
               if (var13 != null) {
                  for (InventoryItem var15 : containerTreeItems(var12)) {
                     if (var15 instanceof Food) {
                        Food var16 = (Food)var15;
                        if (var16.getContainer() != null && hasHungerRelief(var16) && var1.getInventory().hasRoomFor(var1, var16)) {
                           String var17 = foodItemKey(var11, var16);
                           if (!isReservedByOther(var1, var17, var5)) {
                              SafehouseFoodSystem.FoodCategory var18 = classifyFood(var16);
                              if (canUseForMeal(var18, var3, var4, var2)) {
                                 float var19 = hungerRelief(var16);
                                 float var20 = mealScore(var18, var19, var9, var1, var13);
                                 if (var20 < var8) {
                                    var8 = var20;
                                    var7 = new SafehouseFoodSystem.FoodCandidate(var11, var15.getContainer(), var16, var13, var17);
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

      return var7;
   }

   private static boolean hasCookableSupply(FactionBase var0, long var1) {
      if (var0 == null) {
         return false;
      } else {
         for (FactionBase.StorageAssignment var4 : var0.storageAssignments) {
            if (isFoodStorage(var4)) {
               ItemContainer var5 = SafehouseStorageAccess.resolveStorage(var4);
               if (var5 != null && var5.getItems() != null) {
                  for (InventoryItem var7 : containerTreeItems(var5)) {
                     if (var7 instanceof Food) {
                        Food var8 = (Food)var7;
                        if (var8.getContainer() != null) {
                           SafehouseFoodSystem.FoodCategory var9 = classifyFood(var8);
                           if (var9 == SafehouseFoodSystem.FoodCategory.RAW_INGREDIENT
                              || var9 == SafehouseFoodSystem.FoodCategory.SAFE_RAW_INGREDIENT
                              || var9 == SafehouseFoodSystem.FoodCategory.RAW_DANGEROUS
                              || var9 == SafehouseFoodSystem.FoodCategory.FROZEN_COOKED
                              || var9 == SafehouseFoodSystem.FoodCategory.COLD_COOKED) {
                              return true;
                           }
                        }
                     }
                  }
               }
            }
         }

         return false;
      }
   }

   private static boolean hasRecipeSupply(IsoNPC var0, FactionBase var1, long var2) {
      if (var0 != null && var1 != null) {
         for (RecipeInspection var5 : RECIPE_COOKING.inspectAll(var0, var1, var2)) {
            if (var5 != null && var5.enabled && var5.plan != null) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean cookAvailable(IsoNPC var0) {
      for (IsoNPC var2 : new ArrayList<>(NPCManager.getInstance().getPhasedInNPCs())) {
         if (var2 != null
            && var2.getNPCData() != null
            && !var2.isDead()
            && !var2.isAsleep()
            && var2.getVehicle() == null
            && NPCManager.isBaseResident(var2.getNPCData())
            && SafehouseManager.getInstance().getBaseForNPC(var2) == SafehouseManager.getInstance().getBaseForNPC(var0)
            && SafehouseJob.fromString(var2.getNPCData().safehouseJob) == SafehouseJob.COOK) {
            return true;
         }
      }

      return cookIsRequester(var0);
   }

   private static boolean cookIsRequester(IsoNPC var0) {
      return var0 != null && var0.getNPCData() != null && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.COOK;
   }

   private static void updateCookStatus(IsoNPC var0, FactionBase var1) {
      if (var0 != null && var0.getNPCData() != null) {
         long var2 = System.currentTimeMillis();
         updateCookStatus(var0, var1, pendingRequestCount(var1, var2), var2);
      }
   }

   private static void updateCookStatus(IsoNPC var0, FactionBase var1, int var2, long var3) {
      if (var0 != null && var0.getNPCData() != null) {
         if (var2 <= 0) {
            var0.getBlackboard().remove("safehouse.food.cookStatusCheck");
            setTask(var0, "COOK_IDLE");
         } else if (var0.getBlackboard().getLong("safehouse.food.cookStatusCheck", 0L) <= var3) {
            var0.getBlackboard().set("safehouse.food.cookStatusCheck", var3 + 5000L);
            FactionBase var5 = var1 != null ? var1 : SafehouseManager.getInstance().getBaseForNPC(var0);
            if (readyMealCount(var5, var3) >= var2) {
               setTask(var0, "COOK_MEALS_READY " + var2);
            } else if (!hasCookingStation(var5)) {
               setTask(var0, "COOK_NO_STATION " + var2);
            } else if (!hasCookableSupply(var5, var3) && !hasRecipeSupply(var0, var5, var3)) {
               setTask(var0, "COOK_NO_INGREDIENTS " + var2);
            } else {
               setTask(var0, "COOK_REQUESTS " + var2);
            }
         }
      }
   }

   private static boolean hasCookingStation(FactionBase var0) {
      if (var0 == null) {
         return false;
      } else {
         for (FactionBase.StorageAssignment var2 : var0.storageAssignments) {
            if (SafehouseStorageAccess.hasRole(var2, "COOKING") && SafehouseStorageAccess.resolveStorage(var2) != null) {
               return true;
            }
         }

         return false;
      }
   }

   private static boolean isFoodStorage(FactionBase.StorageAssignment var0) {
      return var0 != null && SafehouseStorageAccess.hasAnyFoodRole(var0);
   }

   private static FactionBase.StorageAssignment findFoodDestination(InventoryItem var0, IsoNPC var1, NPCMoveTargets.Point var2) {
      FactionBase var3 = SafehouseManager.getInstance().getBaseForNPC(var1);
      return var3 != null && var0 != null ? nearestFoodStorage(var3, SafehouseHaulerJob.classifyRole(var0), var0, var1, var2) : null;
   }

   private static FactionBase.StorageAssignment nearestFoodStorage(FactionBase var0, String var1, InventoryItem var2, IsoNPC var3, NPCMoveTargets.Point var4) {
      if (var0 != null && var2 != null) {
         FactionBase.StorageAssignment var5 = null;
         float var6 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var8 : var0.storageAssignments) {
            if (SafehouseStorageAccess.acceptsDeposit(var8, var1)) {
               ItemContainer var9 = SafehouseStorageAccess.resolveStorage(var8);
               if (SafehouseStorageAccess.storageCanAccept(var9, var2, var3)) {
                  NPCMoveTargets.Point var10 = SafehouseStorageAccess.storagePoint(var3, var8);
                  if (var10 != null) {
                     float var11 = var4 != null ? var4.x : (var3 != null ? var3.getX() : var10.x);
                     float var12 = var4 != null ? var4.y : (var3 != null ? var3.getY() : var10.y);
                     float var13 = NPCMoveTargets.distanceSq(var11, var12, var10.x, var10.y);
                     if (var2 instanceof Food && SafehouseFoodRole.prefersColdStorage((Food)var2)) {
                        var13 += coldStorageBias(var9);
                     }

                     if (SafehouseStorageAccess.betterDestination(var8, var1, var13, var5, var6)) {
                        var6 = var13;
                        var5 = var8;
                     }
                  }
               }
            }
         }

         return var5;
      } else {
         return null;
      }
   }

   private static float coldStorageBias(ItemContainer var0) {
      if (var0 == null) {
         return 0.0F;
      } else {
         String var1 = safeLower(var0.getType());
         String var2 = "";

         try {
            IsoObject var3 = var0.getParent();
            if (var3 != null) {
               var2 = safeLower(var3.getName()) + " " + safeLower(var3.getSpriteName());
            }
         } catch (Throwable var4) {
         }

         String var5 = var1 + " " + var2;
         if (var5.contains("freezer")) {
            return -4.0F;
         } else {
            return !var5.contains("fridge") && !var5.contains("refrigerator") ? 0.0F : -3.0F;
         }
      }
   }

   private static SafehouseFoodSystem.FoodCategory classifyFood(Food var0) {
      if (SafehouseFoodRole.isUnsafeFood(var0)) {
         return SafehouseFoodSystem.FoodCategory.BAD_OR_BURNT;
      } else if (hasOpeningRecipe(var0)) {
         return SafehouseFoodSystem.FoodCategory.EMERGENCY_NONPERISHABLE;
      } else if (var0.isFrozen() && var0.isCooked()) {
         return SafehouseFoodSystem.FoodCategory.FROZEN_COOKED;
      } else if (var0.isCooked()) {
         return SafehouseFoodSystem.FoodCategory.READY_MEAL;
      } else if (var0.isbDangerousUncooked()) {
         return SafehouseFoodSystem.FoodCategory.RAW_DANGEROUS;
      } else {
         String var1 = SafehouseFoodRole.storageRoleFor(var0);
         if ("FOOD_PANTRY".equals(var1)) {
            return SafehouseFoodSystem.FoodCategory.PANTRY_INGREDIENT;
         } else if (var0.isCookable()) {
            return "FOOD_FRESH".equals(var1) ? SafehouseFoodSystem.FoodCategory.SAFE_RAW_INGREDIENT : SafehouseFoodSystem.FoodCategory.RAW_INGREDIENT;
         } else {
            return !"FOOD_FRESH".equals(var1) && !isLikelyPerishable(var0)
               ? SafehouseFoodSystem.FoodCategory.EMERGENCY_NONPERISHABLE
               : SafehouseFoodSystem.FoodCategory.PERISHABLE;
         }
      }
   }

   private static boolean canUseForMeal(SafehouseFoodSystem.FoodCategory var0, boolean var1, boolean var2, float var3) {
      if (var0 == SafehouseFoodSystem.FoodCategory.READY_MEAL) {
         return true;
      } else if (var0 != SafehouseFoodSystem.FoodCategory.COLD_COOKED) {
         if (var0 == SafehouseFoodSystem.FoodCategory.SAFE_RAW_INGREDIENT || var0 == SafehouseFoodSystem.FoodCategory.PERISHABLE) {
            return true;
         } else if (!var1) {
            return false;
         } else if (var0 == SafehouseFoodSystem.FoodCategory.EMERGENCY_NONPERISHABLE) {
            return true;
         } else {
            return var0 == SafehouseFoodSystem.FoodCategory.PANTRY_INGREDIENT ? var3 >= 0.75F : false;
         }
      } else {
         return var2 || var1;
      }
   }

   private static boolean needsCookingWork(SafehouseFoodSystem.FoodCategory var0) {
      return var0 == SafehouseFoodSystem.FoodCategory.COLD_COOKED
         || var0 == SafehouseFoodSystem.FoodCategory.FROZEN_COOKED
         || var0 == SafehouseFoodSystem.FoodCategory.RAW_INGREDIENT
         || var0 == SafehouseFoodSystem.FoodCategory.SAFE_RAW_INGREDIENT
         || var0 == SafehouseFoodSystem.FoodCategory.RAW_DANGEROUS;
   }

   private static boolean isCookReady(Food var0, SafehouseFoodSystem.FoodCategory var1) {
      if (var0 == null || isUnsafeCookResult(var0)) {
         return false;
      } else if (var1 == SafehouseFoodSystem.FoodCategory.COLD_COOKED) {
         return var0.getHeat() >= 1.3F;
      } else if (var1 == SafehouseFoodSystem.FoodCategory.FROZEN_COOKED) {
         return !var0.isFrozen() && var0.getHeat() >= 1.3F;
      } else {
         return var1 != SafehouseFoodSystem.FoodCategory.RAW_INGREDIENT
               && var1 != SafehouseFoodSystem.FoodCategory.SAFE_RAW_INGREDIENT
               && var1 != SafehouseFoodSystem.FoodCategory.RAW_DANGEROUS
            ? false
            : var0.isCooked() && !var0.isBurnt();
      }
   }

   private static boolean isUnsafeCookResult(Food var0) {
      return var0 == null ? true : var0.isRotten() || var0.isTainted() || var0.isPoison() || var0.getPoisonPower() > 0 || var0.isBurnt();
   }

   private static float cookRouteScore(IsoNPC var0, NPCMoveTargets.Point var1, NPCMoveTargets.Point var2) {
      if (var0 != null && var1 != null && var2 != null) {
         float var3 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var1.x, var1.y)
            + NPCMoveTargets.distanceSq(var1.x, var1.y, var2.x, var2.y)
            + NPCMoveTargets.distanceSq(var2.x, var2.y, var1.x, var1.y);
         if (var1.z != var2.z) {
            var3 += 128.0F * Math.abs(var1.z - var2.z);
         }

         return var3;
      } else {
         return Float.MAX_VALUE;
      }
   }

   private static float cookCategoryBias(SafehouseFoodSystem.FoodCategory var0) {
      if (var0 == SafehouseFoodSystem.FoodCategory.COLD_COOKED) {
         return 0.0F;
      } else if (var0 == SafehouseFoodSystem.FoodCategory.FROZEN_COOKED) {
         return 0.5F;
      } else if (var0 == SafehouseFoodSystem.FoodCategory.RAW_DANGEROUS) {
         return 1.0F;
      } else {
         return var0 != SafehouseFoodSystem.FoodCategory.RAW_INGREDIENT && var0 != SafehouseFoodSystem.FoodCategory.SAFE_RAW_INGREDIENT ? 10.0F : 1.4F;
      }
   }

   private static float mealScore(SafehouseFoodSystem.FoodCategory var0, float var1, float var2, IsoNPC var3, NPCMoveTargets.Point var4) {
      float var5 = var1 >= var2 ? var1 - var2 : var2 - var1 + 1.0F;
      float var6 = NPCMoveTargets.distanceSq(var3.getX(), var3.getY(), var4.x, var4.y);
      float var7 = 0.0F;
      if (var0 == SafehouseFoodSystem.FoodCategory.COLD_COOKED) {
         var7 = 0.25F;
      }

      if (var0 == SafehouseFoodSystem.FoodCategory.EMERGENCY_NONPERISHABLE) {
         var7 = 1.0F;
      }

      if (var0 == SafehouseFoodSystem.FoodCategory.SAFE_RAW_INGREDIENT) {
         var7 = 1.4F;
      }

      if (var0 == SafehouseFoodSystem.FoodCategory.PERISHABLE) {
         var7 = 1.6F;
      }

      if (var0 == SafehouseFoodSystem.FoodCategory.PANTRY_INGREDIENT) {
         var7 = 3.0F;
      }

      return var5 * 10.0F + var6 * 0.03F + var7;
   }

   private static boolean isSafeFood(Food var0) {
      if (var0 == null) {
         return false;
      } else if (var0.isRotten() || var0.isTainted() || var0.isPoison() || var0.getPoisonPower() > 0) {
         return false;
      } else {
         return var0.isBurnt() ? false : !var0.isbDangerousUncooked() || var0.isCooked();
      }
   }

   private static boolean hasHungerRelief(Food var0) {
      return hungerRelief(var0) > 0.0F;
   }

   private static float hungerRelief(Food var0) {
      if (var0 == null) {
         return 0.0F;
      } else {
         try {
            float var1 = Math.max(0.0F, -var0.getHungerChange());
            return var1 > 0.001F ? var1 : (hasOpeningRecipe(var0) ? 0.25F : 0.0F);
         } catch (Throwable var2) {
            return 0.0F;
         }
      }
   }

   private static boolean hasOpeningRecipe(Food var0) {
      if (var0 == null) {
         return false;
      } else {
         String var1 = var0.getOpeningRecipe();
         return var1 != null && !var1.trim().isEmpty();
      }
   }

   private static boolean hasSafeInventoryFood(IsoNPC var0, float var1) {
      if (var0 != null && var0.getInventory() != null) {
         ArrayList<InventoryItem> var2 = new ArrayList();
         collectInventory(var0.getInventory(), var2, 0);
         float var3 = Math.max(0.03F, var1 - 0.05F);
         Food var4 = null;
         float var5 = 0.0F;

         for (InventoryItem var7 : var2) {
            if (var7 instanceof Food) {
               Food var8 = (Food)var7;
               float var9 = hungerRelief(var8);
               if (isSafeFood(var8) && !(var9 <= 0.0F) && !isLikelyAlcoholic(var8)) {
                  if (var9 >= var3) {
                     return true;
                  }

                  if (var9 > var5) {
                     var5 = var9;
                     var4 = var8;
                  }
               }
            }
         }

         return var4 != null;
      } else {
         return false;
      }
   }

   private static void collectInventory(ItemContainer var0, ArrayList<InventoryItem> var1, int var2) {
      if (var0 != null && var2 <= 6 && var0.getItems() != null) {
         for (InventoryItem var4 : new ArrayList<>(var0.getItems())) {
            if (var4 != null && var4.getContainer() == var0) {
               var1.add(var4);
               if (var4 instanceof InventoryContainer) {
                  collectInventory(((InventoryContainer)var4).getInventory(), var1, var2 + 1);
               }
            }
         }
      }
   }

   private static ArrayList<InventoryItem> containerTreeItems(ItemContainer var0) {
      ArrayList var1 = new ArrayList();
      collectInventory(var0, var1, 0);
      return var1;
   }

   private static boolean containsContainerTree(ItemContainer var0, ItemContainer var1, int var2) {
      if (var0 != null && var1 != null && var2 <= 6) {
         if (var0 == var1) {
            return true;
         } else if (var0.getItems() == null) {
            return false;
         } else {
            for (InventoryItem var4 : new ArrayList<>(var0.getItems())) {
               if (var4 instanceof InventoryContainer
                  && var4.getContainer() == var0
                  && containsContainerTree(((InventoryContainer)var4).getInventory(), var1, var2 + 1)) {
                  return true;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean isLikelyPerishable(Food var0) {
      try {
         return var0.canBeFrozen() && !var0.isPackaged();
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean isLikelyAlcoholic(Food var0) {
      String var1 = safeLower(var0.getFullType());
      String var2 = safeLower(var0.getType());
      return var1.contains("beer")
         || var1.contains("wine")
         || var1.contains("whiskey")
         || var1.contains("whisky")
         || var1.contains("bourbon")
         || var1.contains("vodka")
         || var1.contains("tequila")
         || var2.contains("beer")
         || var2.contains("wine")
         || var2.contains("whiskey")
         || var2.contains("whisky")
         || var2.contains("bourbon")
         || var2.contains("vodka")
         || var2.contains("tequila");
   }

   private static boolean queuePlanMove(IsoNPC var0, SafehouseFoodSystem.FoodPlan var1, NPCMoveTargets.Point var2, SafehouseFoodSystem.Step var3) {
      if (hasRunnableTask(var0)) {
         return true;
      } else if (var2 == null) {
         return false;
      } else {
         NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var2, "SafehouseFood");
         if (var4 == null) {
            return false;
         } else {
            NPCMoveTargets.markWalkOnly(var4);
            var0.getTaskRunner().addTask(var0, tagTask(var4, "SafehouseFood"));
            var1.markStep(var3);
            return true;
         }
      }
   }

   private static boolean queueCookMove(IsoNPC var0, SafehouseFoodSystem.CookPlan var1, NPCMoveTargets.Point var2, SafehouseFoodSystem.CookStep var3) {
      if (hasRunnableTask(var0)) {
         return true;
      } else if (var2 == null) {
         return false;
      } else {
         NPCTask var4 = NPCMoveTargets.moveToInteractionPoint(var2, "SafehouseFood");
         if (var4 == null) {
            return false;
         } else {
            NPCMoveTargets.markWalkOnly(var4);
            var0.getTaskRunner().addTask(var0, tagTask(var4, "SafehouseFood"));
            var1.markStep(var3);
            return true;
         }
      }
   }

   private static boolean isAtPoint(IsoNPC var0, NPCMoveTargets.Point var1) {
      return NPCMoveTargets.isAtPoint(var0, var1, 0.42249995F);
   }

   private static boolean hasRunnableTask(IsoNPC var0) {
      return var0 != null && var0.getTaskRunner() != null ? var0.getTaskRunner().hasRunnableTaskFromSource("SafehouseFood", "SafehouseFoodReturn") : false;
   }

   private static NPCTask tagTask(NPCTask var0, String var1) {
      return var0 != null ? var0.setExtra("source", var1) : null;
   }

   private static boolean hasRunningMoveTask(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         NPCTask var1 = var0.getTaskRunner().getActiveTask();
         return var1 != null && !var1.isDone() ? "MoveToSmart".equals(var1.type) || "MoveTo".equals(var1.type) : false;
      } else {
         return false;
      }
   }

   private static boolean hasOnlyIdleWait(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         boolean var1 = false;
         NPCTask var2 = var0.getTaskRunner().getActiveTask();
         if (var2 != null && !var2.isDone()) {
            if (!isIdleWaitTask(var2)) {
               return false;
            }

            var1 = true;
         }

         for (NPCTask var4 : var0.getTaskRunner().getTaskQueue()) {
            if (var4 != null && !var4.isDone()) {
               if (!isIdleWaitTask(var4)) {
                  return false;
               }

               var1 = true;
            }
         }

         return var1;
      } else {
         return false;
      }
   }

   private static boolean isIdleWaitTask(NPCTask var0) {
      return var0 != null && !var0.isDone() && "Wait".equals(var0.type);
   }

   private static SafehouseFoodSystem.FoodPlan currentPlan(IsoNPC var0) {
      Object var1 = var0.getBlackboard().get("safehouse.food.plan");
      return var1 instanceof SafehouseFoodSystem.FoodPlan ? (SafehouseFoodSystem.FoodPlan)var1 : null;
   }

   private static SafehouseFoodSystem.MealSearchPlan currentMealSearch(IsoNPC var0) {
      if (var0 != null && var0.getBlackboard() != null) {
         Object var1 = var0.getBlackboard().get("safehouse.food.mealSearchPlan");
         return var1 instanceof SafehouseFoodSystem.MealSearchPlan ? (SafehouseFoodSystem.MealSearchPlan)var1 : null;
      } else {
         return null;
      }
   }

   private static SafehouseFoodSystem.MealDeliveryPlan currentMealDelivery(IsoNPC var0) {
      if (var0 != null && var0.getBlackboard() != null) {
         Object var1 = var0.getBlackboard().get("safehouse.food.mealDeliveryPlan");
         return var1 instanceof SafehouseFoodSystem.MealDeliveryPlan ? (SafehouseFoodSystem.MealDeliveryPlan)var1 : null;
      } else {
         return null;
      }
   }

   private static SafehouseFoodSystem.CookPlan currentCookPlan(IsoNPC var0) {
      Object var1 = var0.getBlackboard().get("safehouse.food.cookPlan");
      return var1 instanceof SafehouseFoodSystem.CookPlan ? (SafehouseFoodSystem.CookPlan)var1 : null;
   }

   private static void clearPlan(IsoNPC var0) {
      Object var1 = var0.getBlackboard().get("safehouse.food.plan");
      if (!(var1 instanceof SafehouseFoodSystem.FoodPlan)) {
         var0.getBlackboard().remove("safehouse.food.plan");
      } else {
         releaseReservation(var0, (SafehouseFoodSystem.FoodPlan)var1);
         var0.getBlackboard().remove("safehouse.food.plan");
         var0.getTaskRunner().reset(var0);
      }
   }

   private static void abandonPlan(IsoNPC var0, SafehouseFoodSystem.FoodPlan var1, String var2) {
      DebugLog.log("[NPCFW] Food plan abandoned (" + var2 + "): " + (var1 != null ? var1.debugKey() : "null"));
      clearPlan(var0);
      var0.getBlackboard().set("safehouse.food.cooldown", 3.0F);
      setFoodIdle(var0);
   }

   private static void finishCookPlan(IsoNPC var0, SafehouseFoodSystem.CookPlan var1) {
      SafehouseFoodSystem.ActiveCookRequest var2 = takeActiveCookRequest(var0);
      ArrayList var3 = directCookOutputs(var1);
      turnOffStationIfOwned(var1);
      clearCookPlan(var0);
      if (var2 != null && var2.requiresDelivery()) {
         startMealDelivery(var0, var2, var3, System.currentTimeMillis());
      }

      var0.getBlackboard().set("safehouse.food.cooldown", 0.5F);
      if (currentMealDelivery(var0) == null) {
         setTask(var0, "COOK_DONE");
      }

      notifyMealAvailabilityChanged();
   }

   private static ArrayList<InventoryItem> directCookOutputs(SafehouseFoodSystem.CookPlan var0) {
      ArrayList var1 = new ArrayList();
      if (var0 == null) {
         return var1;
      } else {
         for (SafehouseFoodSystem.CookEntry var3 : var0.entries) {
            if (var3 != null && var3.food != null && var3.completed) {
               Food var4 = var3.food;
               if (isSafeFood(var4) && !(var4.getHungerChange() >= -0.001F)) {
                  var1.add(var4);
               }
            }
         }

         return var1;
      }
   }

   private static void clearCookPlan(IsoNPC var0) {
      Object var1 = var0.getBlackboard().get("safehouse.food.cookPlan");
      if (var1 instanceof SafehouseFoodSystem.CookPlan) {
         SafehouseFoodSystem.CookPlan var2 = (SafehouseFoodSystem.CookPlan)var1;
         turnOffStationIfOwned(var2);
         CookingStationSafety.release(var0);
         releaseReservation(var0, var2);
      }

      var0.getBlackboard().remove("safehouse.food.cookPlan");
      var0.getTaskRunner().reset(var0);
   }

   private static void pauseCookPlan(IsoNPC var0, SafehouseFoodSystem.CookPlan var1, long var2, String var4) {
      if (var0 != null && var1 != null) {
         renewReservation(var0, var1, var2);
         if (!var1.paused) {
            if (var0.getTaskRunner() != null) {
               var0.getTaskRunner().reset(var0);
            }

            var1.pauseForInterruption();
            DebugLog.log("[NPCFW] Direct cook plan paused (" + safeText(var4, "interrupted") + "): " + var1.debugKey());
         }

         turnOffStationIfOwned(var1);
         setTask(var0, "COOK_DIRECT_INTERRUPTED");
      }
   }

   private static void abandonCookPlan(IsoNPC var0, SafehouseFoodSystem.CookPlan var1, String var2) {
      DebugLog.log("[NPCFW] Cook plan abandoned (" + var2 + "): " + (var1 != null ? var1.debugKey() : "null"));
      clearCookPlan(var0);
      requeueActiveCookRequest(var0, var2);
      var0.getBlackboard().set("safehouse.food.cooldown", 3.0F);
      setFoodIdle(var0);
   }

   private static boolean ensureStationActive(SafehouseFoodSystem.CookPlan var0, ItemContainer var1) {
      if (var0 == null || var1 == null) {
         return false;
      } else if (hasForeignCookingFood(var1, var0)) {
         return false;
      } else {
         if (!var0.checkedStationInitialState) {
            var0.stationWasActive = CookingStationSafety.isActive(var1);
            var0.checkedStationInitialState = true;
            if (var0.stationWasActive) {
               return false;
            }
         }

         if (var0.activatedStation) {
            if (var0.heatedStation != var1) {
               return false;
            } else if (CookingStationSafety.isActive(var1)) {
               return true;
            } else {
               CookingStationSafety.markManuallyStopped(var1);
               return false;
            }
         } else if (!CookingStationSafety.turnOn(var1)) {
            return false;
         } else {
            var0.activatedStation = true;
            var0.heatedStation = var1;
            var0.stationProgress = Float.NEGATIVE_INFINITY;
            var0.stationLastProgressMs = 0L;

            try {
               var1.addItemsToProcessItems();
            } catch (Throwable var3) {
            }

            return true;
         }
      }
   }

   private static boolean turnOffStationIfOwned(SafehouseFoodSystem.CookPlan var0) {
      if (var0 != null && var0.activatedStation && !var0.stationWasActive) {
         ItemContainer var1 = var0.heatedStation != null ? var0.heatedStation : SafehouseStorageAccess.resolveStorage(var0.stationStorage);
         if (!CookingStationSafety.turnOff(var1)) {
            return false;
         } else {
            var0.activatedStation = false;
            var0.heatedStation = null;
            return true;
         }
      } else {
         return true;
      }
   }

   private static boolean reserveFood(IsoNPC var0, String var1, long var2) {
      if (var1 == null) {
         return true;
      } else {
         SafehouseFoodSystem.Reservation var4 = RESERVATIONS.get(var1);
         String var5 = ownerKey(var0);
         if (var4 != null && var4.expiresAtMs > var2 && !var5.equals(var4.ownerKey)) {
            return false;
         } else {
            RESERVATIONS.put(var1, new SafehouseFoodSystem.Reservation(var5, var2 + 25000L));
            return true;
         }
      }
   }

   private static boolean reserveCookPlan(IsoNPC var0, SafehouseFoodSystem.CookPlan var1, long var2) {
      if (var1 == null) {
         return true;
      } else {
         String var4 = ownerKey(var0);

         for (SafehouseFoodSystem.CookEntry var6 : var1.entries) {
            if (var6 != null && var6.reservationKey != null && !var6.skipped) {
               SafehouseFoodSystem.Reservation var7 = RESERVATIONS.get(var6.reservationKey);
               if (var7 != null && var7.expiresAtMs > var2 && !var4.equals(var7.ownerKey)) {
                  return false;
               }
            }
         }

         for (SafehouseFoodSystem.CookEntry var9 : var1.entries) {
            if (var9 != null && var9.reservationKey != null && !var9.skipped) {
               RESERVATIONS.put(var9.reservationKey, new SafehouseFoodSystem.Reservation(var4, var2 + 25000L));
            }
         }

         return true;
      }
   }

   private static void renewReservation(IsoNPC var0, SafehouseFoodSystem.FoodPlan var1, long var2) {
      if (var1 != null && var1.reservationKey != null) {
         SafehouseFoodSystem.Reservation var4 = RESERVATIONS.get(var1.reservationKey);
         String var5 = ownerKey(var0);
         if (var4 == null || var5.equals(var4.ownerKey)) {
            RESERVATIONS.put(var1.reservationKey, new SafehouseFoodSystem.Reservation(var5, var2 + 25000L));
         }
      }
   }

   private static void renewReservation(IsoNPC var0, SafehouseFoodSystem.CookPlan var1, long var2) {
      if (var1 != null) {
         String var4 = ownerKey(var0);

         for (SafehouseFoodSystem.CookEntry var6 : var1.entries) {
            if (var6 != null && var6.reservationKey != null && !var6.skipped && !var6.completed) {
               SafehouseFoodSystem.Reservation var7 = RESERVATIONS.get(var6.reservationKey);
               if (var7 == null || var4.equals(var7.ownerKey)) {
                  RESERVATIONS.put(var6.reservationKey, new SafehouseFoodSystem.Reservation(var4, var2 + 25000L));
               }
            }
         }
      }
   }

   private static void releaseReservation(IsoNPC var0, SafehouseFoodSystem.FoodPlan var1) {
      if (var1 != null && var1.reservationKey != null) {
         SafehouseFoodSystem.Reservation var2 = RESERVATIONS.get(var1.reservationKey);
         if (var2 == null || ownerKey(var0).equals(var2.ownerKey)) {
            RESERVATIONS.remove(var1.reservationKey);
         }
      }
   }

   private static void releaseReservation(IsoNPC var0, SafehouseFoodSystem.CookPlan var1) {
      if (var1 != null) {
         String var2 = ownerKey(var0);

         for (SafehouseFoodSystem.CookEntry var4 : var1.entries) {
            if (var4 != null && var4.reservationKey != null) {
               SafehouseFoodSystem.Reservation var5 = RESERVATIONS.get(var4.reservationKey);
               if (var5 == null || var2.equals(var5.ownerKey)) {
                  RESERVATIONS.remove(var4.reservationKey);
               }
            }
         }
      }
   }

   public static boolean isItemReservedByOther(IsoNPC var0, FactionBase.StorageAssignment var1, InventoryItem var2) {
      if (var1 != null && var2 != null) {
         long var3 = System.currentTimeMillis();
         return isReservedByOther(var0, foodItemKey(var1, var2), var3)
            || isReservedByOther(var0, CookingContextSnapshot.reservationKey(var1, var2.getContainer(), var2), var3);
      } else {
         return false;
      }
   }

   private static boolean isReservedByOther(IsoNPC var0, String var1, long var2) {
      if (var1 == null) {
         return false;
      } else {
         SafehouseFoodSystem.Reservation var4 = RESERVATIONS.get(var1);
         if (var4 == null) {
            return false;
         } else if (var4.expiresAtMs <= var2) {
            RESERVATIONS.remove(var1);
            return false;
         } else {
            return !ownerKey(var0).equals(var4.ownerKey);
         }
      }
   }

   public static void markSharedMeal(InventoryItem var0) {
      if (var0 != null) {
         var0.getModData().rawset("npcfwSharedMeal", Boolean.TRUE);
      }
   }

   public static boolean isSharedMeal(InventoryItem var0) {
      return var0 != null && var0.hasModData() && Boolean.TRUE.equals(var0.getModData().rawget("npcfwSharedMeal"));
   }

   public static void markUsedReturnItem(InventoryItem var0) {
      if (var0 != null) {
         var0.getModData().rawset("npcfwUsedItemReturn", Boolean.TRUE);
      }
   }

   public static boolean isUsedReturnItem(InventoryItem var0) {
      return var0 != null && var0.hasModData() && Boolean.TRUE.equals(var0.getModData().rawget("npcfwUsedItemReturn"));
   }

   public static void queueUsedItemReturn(IsoNPC var0, InventoryItem var1) {
      if (var0 != null
         && var1 != null
         && var1.getContainer() == var0.getInventory()
         && !var1.isFavorite()
         && !NPCItemTransferExecutor.isProtectedEquippedItem(var0, var1)) {
         markUsedReturnItem(var1);
         COOK_RETURN_SESSIONS.computeIfAbsent(ownerKey(var0), var0x -> new SafehouseFoodSystem.CookingReturnSession())
            .items
            .putIfAbsent(var1, new SafehouseFoodSystem.CookingReturnEntry(var1, null, null, false));
      }
   }

   public static boolean isSpentMealItem(InventoryItem var0) {
      if (var0 != null && !(var0 instanceof Food)) {
         FluidContainer var1 = SafehouseFoodRole.fluidOf(var0);
         return var1 != null && !var1.isEmpty()
            ? false
            : var0.hasTag(ItemTag.EMPTY_CAN) || var1 != null && "TOOLS_COOKING".equals(SafehouseToolRole.storageRoleFor(var0));
      } else {
         return false;
      }
   }

   private static void recoverUsedItems(IsoNPC var0, FactionBase var1, long var2) {
      Object var4 = var0.getBlackboard().get("safehouse.food.usedReturnScan");
      if (var1 != null && var0.getInventory() != null && (!(var4 instanceof Number) || ((Number)var4).longValue() <= var2)) {
         var0.getBlackboard().set("safehouse.food.usedReturnScan", var2 + 4000L);
         boolean var5 = var0.getStats() != null && var0.getStats().get(CharacterStat.HUNGER) >= 0.15F;

         for (InventoryItem var7 : var0.getInventory().getItems()) {
            if (var7 != null && !var7.isFavorite() && !NPCItemTransferExecutor.isProtectedEquippedItem(var0, var7) && (!(var7 instanceof Food) || !var5)) {
               boolean var8 = false;
               if (var7 instanceof Literature) {
                  Literature var9 = (Literature)var7;
                  var8 = var0.getAlreadyReadBook() != null && var0.getAlreadyReadBook().contains(var7.getFullType())
                     || var9.getNumberOfPages() > 0 && var0.getAlreadyReadPages(var7.getFullType()) >= var9.getNumberOfPages();
                  if (var7.hasModData()) {
                     Object var10 = var7.getModData().rawget("literatureTitle");
                     var8 |= var10 instanceof String && var0.isLiteratureRead((String)var10);
                  }
               }

               if ((isUsedReturnItem(var7) || isSharedMeal(var7) || isSpentMealItem(var7) || var8) && !SafehouseLeisureSystem.isItemInUse(var7)) {
                  queueUsedItemReturn(var0, var7);
               }
            }
         }
      }
   }

   public static void clearUsedReturnItem(InventoryItem var0) {
      if (var0 != null && var0.hasModData()) {
         var0.getModData().rawset("npcfwUsedItemReturn", null);
         var0.getModData().rawset("npcfwSharedMeal", null);
      }
   }

   private static void recordRecipeReturnItems(IsoNPC var0, RecipePlan var1) {
      if (var0 != null && var1 != null) {
         String var2 = ownerKey(var0);
         SafehouseFoodSystem.CookingReturnSession var3 = COOK_RETURN_SESSIONS.computeIfAbsent(var2, var0x -> new SafehouseFoodSystem.CookingReturnSession());
         var3.returning = false;

         for (RecipePlan.PlannedItem var5 : var1.reservedItems) {
            if (var5 != null && var5.item != null) {
               var3.items
                  .putIfAbsent(var5.item, new SafehouseFoodSystem.CookingReturnEntry(var5.item, var5.storage, var5.originalContainer, preferToolReturn(var5)));
            }
         }

         if (var3.items.isEmpty()) {
            COOK_RETURN_SESSIONS.remove(var2);
         }
      }
   }

   private static boolean tickCookingReturns(IsoNPC var0, FactionBase var1, long var2, boolean var4) {
      if (var0 == null) {
         return false;
      } else {
         String var5 = ownerKey(var0);
         SafehouseFoodSystem.CookingReturnSession var6 = COOK_RETURN_SESSIONS.get(var5);
         if (var6 == null) {
            return false;
         } else if (!RECIPE_COOKING.hasActiveJob(var0)
            && currentCookPlan(var0) == null
            && currentPlan(var0) == null
            && currentMealDelivery(var0) == null
            && !ACTIVE_COOK_REQUESTS.containsKey(var5)
            && (!var4 || queuedCookRequestCount(var0, var2) <= 0)) {
            Iterator var7 = var6.items.entrySet().iterator();

            while (var7.hasNext()) {
               SafehouseFoodSystem.CookingReturnEntry var8 = (SafehouseFoodSystem.CookingReturnEntry)((Entry)var7.next()).getValue();
               InventoryItem var9 = var8 != null ? var8.item : null;
               if (var9 != null && var9.getContainer() != null) {
                  if (isUsedReturnItem(var9) && (var9.isFavorite() || NPCItemTransferExecutor.isProtectedEquippedItem(var0, var9))) {
                     if (var8.pendingTask != null) {
                        cancelCookingReturnTasks(var0);
                     }

                     var8.clearPendingTask();
                     clearUsedReturnItem(var9);
                     var7.remove();
                  } else {
                     if (var8.pendingTask != null) {
                        if (var8.pendingTask.isActive()) {
                           var6.returning = true;
                           setTask(var0, "COOK_RETURN_ITEMS");
                           return true;
                        }

                        ItemContainer var10 = SafehouseStorageAccess.resolveStorage(var8.pendingStorage);
                        boolean var11 = var8.pendingStore ? var9.getContainer() == var10 : NPCContainerAccess.canReachContainer(var0, var10);
                        if (!var11) {
                           var8.blockStorage(var8.pendingStorage, var2);
                        }

                        var8.clearPendingTask();
                     }

                     if (isValidReturnContainer(var1, var9.getContainer(), var8)) {
                        clearUsedReturnItem(var9);
                        var7.remove();
                     } else if (var9.getContainer() != var0.getInventory()) {
                        var7.remove();
                     } else {
                        if (hasRunnableTask(var0) && !hasCookingReturnTask(var0)) {
                           if (!hasOnlyIdleWait(var0)) {
                              var6.returning = false;
                              return true;
                           }

                           var0.getTaskRunner().reset(var0);
                        }

                        var6.returning = true;
                        if (var2 < var8.nextAttemptMs) {
                           if (!isUsedReturnItem(var9)) {
                              setTask(var0, "COOK_RETURN_BLOCKED");
                              return true;
                           }

                           var6.returning = false;
                        } else {
                           FactionBase.StorageAssignment var14 = findReturnStorage(var0, var1, var8, var2);
                           if (var14 != null) {
                              var8.blockedLogged = false;
                              var8.nextAttemptMs = 0L;
                              ItemContainer var15 = SafehouseStorageAccess.resolveStorage(var14);
                              NPCMoveTargets.Point var12 = SafehouseStorageAccess.reachableStoragePoint(var0, var14);
                              if (var15 != null && var12 != null) {
                                 if (hasRunnableTask(var0)) {
                                    setTask(var0, "COOK_RETURN_ITEMS");
                                    return true;
                                 }

                                 if (!NPCContainerAccess.canReachContainer(var0, var15)) {
                                    NPCTask var16 = NPCMoveTargets.moveToInteractionPoint(var12, "SafehouseFoodReturn");
                                    if (var16 == null) {
                                       var8.nextAttemptMs = var2 + 1000L;
                                       setTask(var0, "COOK_RETURN_BLOCKED");
                                       return true;
                                    }

                                    NPCMoveTargets.markWalkOnly(var16);
                                    var8.trackTask(var16, var14, false);
                                    var0.getTaskRunner().addTask(var0, tagTask(var16, "SafehouseFoodReturn"));
                                    setTask(var0, "COOK_RETURN_ITEMS");
                                    return true;
                                 }

                                 if (!SafehouseStorageAccess.storageCanAccept(var15, var9, var0)) {
                                    var8.blockStorage(var14, var2);
                                    var8.nextAttemptMs = var2;
                                    setTask(var0, "COOK_RETURN_BLOCKED");
                                    return true;
                                 }

                                 NPCTask var13 = NPCItemTransferExecutor.storeInContainer(var9, var15);
                                 NPCItemTransferExecutor.requireAssignedStorage(var13);
                                 var13.setExtra("source", "SafehouseFoodReturn");
                                 var8.trackTask(var13, var14, true);
                                 var0.getTaskRunner().addTask(var0, tagTask(var13, "SafehouseFoodReturn"));
                                 setTask(var0, "COOK_RETURN_ITEMS");
                                 return true;
                              }

                              var8.nextAttemptMs = var2 + 1000L;
                              setTask(var0, "COOK_RETURN_BLOCKED");
                              return true;
                           }

                           if (!var8.blockedLogged) {
                              DebugLog.log(
                                 "[NPCFW] Cooking return waiting; no assigned container can accept "
                                    + safeText(var9.getDisplayName(), var9.getType())
                                    + " yet."
                              );
                              var8.blockedLogged = true;
                           }

                           var8.nextAttemptMs = Math.max(var2 + 1000L, var8.nextDestinationRetryMs(var2));
                           if (!isUsedReturnItem(var9)) {
                              setTask(var0, "COOK_RETURN_BLOCKED");
                              return true;
                           }

                           var6.returning = false;
                        }
                     }
                  }
               } else {
                  var7.remove();
               }
            }

            if (!var6.items.isEmpty()) {
               var6.returning = false;
               return false;
            } else {
               COOK_RETURN_SESSIONS.remove(var5);
               setTask(var0, "COOK_IDLE");
               return true;
            }
         } else {
            var6.returning = false;
            return false;
         }
      }
   }

   private static FactionBase.StorageAssignment findReturnStorage(IsoNPC var0, FactionBase var1, SafehouseFoodSystem.CookingReturnEntry var2, long var3) {
      if (var0 != null && var1 != null && var2 != null && var2.item != null) {
         String var5 = SafehouseHaulerJob.classifyRole(var2.item);
         FactionBase.StorageAssignment var6 = null;
         float var7 = Float.MAX_VALUE;

         for (FactionBase.StorageAssignment var9 : var1.storageAssignments) {
            if (isCompatibleReturnStorage(var9, var2) && !var2.storageBlocked(var9, var3) && returnStorageUsable(var0, var9, var2.item)) {
               float var10 = NPCMoveTargets.distanceSq(var0.getX(), var0.getY(), var9.x, var9.y);
               if (SafehouseStorageAccess.betterDestination(var9, var5, var10, var6, var7)) {
                  var6 = var9;
                  var7 = var10;
               }
            }
         }

         return var6;
      } else {
         return null;
      }
   }

   private static boolean returnStorageUsable(IsoNPC var0, FactionBase.StorageAssignment var1, InventoryItem var2) {
      if (var0 != null && var1 != null && var2 != null) {
         ItemContainer var3 = SafehouseStorageAccess.resolveStorage(var1);
         NPCMoveTargets.Point var4 = SafehouseStorageAccess.reachableStoragePoint(var0, var1);
         return var3 != null && var4 != null && !CookingContextSnapshot.isPlayerOpened(var3) && SafehouseStorageAccess.storageCanAccept(var3, var2, var0);
      } else {
         return false;
      }
   }

   private static boolean isValidReturnContainer(FactionBase var0, ItemContainer var1, SafehouseFoodSystem.CookingReturnEntry var2) {
      if (var0 != null && var1 != null && var2 != null) {
         for (FactionBase.StorageAssignment var4 : var0.storageAssignments) {
            if (var4 != null && SafehouseStorageAccess.resolveStorage(var4) == var1 && isCompatibleReturnStorage(var4, var2)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean isCompatibleReturnStorage(FactionBase.StorageAssignment var0, SafehouseFoodSystem.CookingReturnEntry var1) {
      return var1 != null && SafehouseStorageAccess.acceptsItem(var0, var1.item);
   }

   private static boolean preferToolReturn(RecipePlan.PlannedItem var0) {
      if (var0 == null) {
         return false;
      } else {
         boolean var1 = SafehouseStorageAccess.hasAnyFoodRole(var0.storage);
         boolean var2 = SafehouseStorageAccess.acceptsRole(var0.storage, "TOOLS_COOKING");
         return var2 != var1 ? var2 : var0.reusable;
      }
   }

   private static boolean isCookingReturnTask(NPCTask var0) {
      return var0 != null && "SafehouseFoodReturn".equals(var0.getExtraString("source", ""));
   }

   private static boolean hasCookingReturnTask(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         if (isCookingReturnTask(var0.getTaskRunner().getActiveTask())) {
            return true;
         } else {
            for (NPCTask var2 : var0.getTaskRunner().getTaskQueue()) {
               if (isCookingReturnTask(var2)) {
                  return true;
               }
            }

            return false;
         }
      } else {
         return false;
      }
   }

   private static void cancelCookingReturnTasks(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         if (isCookingReturnTask(var0.getTaskRunner().getActiveTask())) {
            var0.getTaskRunner().cancelActive(var0);
         }

         Iterator var1 = var0.getTaskRunner().getTaskQueue().iterator();

         while (var1.hasNext()) {
            NPCTask var2 = (NPCTask)var1.next();
            if (isCookingReturnTask(var2)) {
               var2.cancel();
               var1.remove();
            }
         }
      }
   }

   private static boolean isAssignedStorage(FactionBase var0, FactionBase.StorageAssignment var1) {
      if (var0 != null && var1 != null) {
         for (FactionBase.StorageAssignment var3 : var0.storageAssignments) {
            if (var3 == var1) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean isCookingReturnActive(IsoNPC var0) {
      SafehouseFoodSystem.CookingReturnSession var1 = var0 != null ? COOK_RETURN_SESSIONS.get(ownerKey(var0)) : null;
      return var1 != null && var1.returning;
   }

   private static boolean hasActiveFoodWork(IsoNPC var0) {
      return hasActiveFoodPlan(var0) || hasRunnableTask(var0) && !hasOnlyIdleWait(var0);
   }

   private static boolean hasActiveFoodPlan(IsoNPC var0) {
      return currentPlan(var0) != null
         || currentCookPlan(var0) != null
         || RECIPE_COOKING.hasActiveJob(var0)
         || currentMealDelivery(var0) != null
         || isCookingReturnActive(var0);
   }

   private static boolean handleRecipeEvent(IsoNPC var0, RecipeCookingService.Event var1) {
      if (var1 == null || var1.outcome == RecipeCookingService.Outcome.IDLE) {
         return false;
      } else if (var1.outcome == RecipeCookingService.Outcome.RUNNING) {
         return true;
      } else if (var1.outcome == RecipeCookingService.Outcome.COMPLETED) {
         GibberishBridge.emit(var0, "cook.ready");
         SafehouseFoodSystem.ActiveCookRequest var2 = takeActiveCookRequest(var0);
         if (var2 != null && var2.requiresDelivery()) {
            startMealDelivery(var0, var2, var1.outputs, System.currentTimeMillis());
         }

         var0.getBlackboard().set("safehouse.food.cooldown", 0.5F);
         if (currentMealDelivery(var0) == null) {
            setTask(var0, "COOK_DONE");
         }

         notifyMealAvailabilityChanged();
         return true;
      } else {
         if (var1.outcome == RecipeCookingService.Outcome.FAILED) {
            GibberishBridge.emit(var0, "cook.failed");
         }

         requeueActiveCookRequest(var0, safeText(var1.reason, "recipe job ended"));
         var0.getBlackboard().set("safehouse.food.cooldown", 3.0F);
         setFoodIdle(var0);
         return false;
      }
   }

   private static void beginActiveCookRequest(IsoNPC var0, String var1) {
      beginActiveCookRequest(var0, var1, null);
   }

   private static void beginActiveCookRequest(IsoNPC var0, String var1, SafehouseFoodSystem.CookRequest var2) {
      if (var0 != null && var1 != null && !var1.trim().isEmpty()) {
         ACTIVE_COOK_REQUESTS.put(
            ownerKey(var0),
            new SafehouseFoodSystem.ActiveCookRequest(
               var1.trim(), var2 != null ? var2.orderId : "", var2 != null ? var2.requesterNpcId : "", var2 != null ? var2.directRecipient : null
            )
         );
         GibberishBridge.emit(var0, "cook.started");
         if (var2 != null && var2.isNpcMealRequest()) {
            SafehouseFoodSystem.MealRequest var3 = REQUESTS.get(var2.requesterNpcId);
            if (var3 != null && var3.requestId.equals(var2.orderId)) {
               var3.state = SafehouseFoodSystem.MealRequestState.COOKING;
               var3.lastSeenMs = System.currentTimeMillis();
            }
         }
      }
   }

   private static void completeActiveCookRequest(IsoNPC var0) {
      SafehouseFoodSystem.ActiveCookRequest var1 = takeActiveCookRequest(var0);
      if (var1 != null && var1.isNpcMealRequest()) {
         cancelMealTicket(var1.orderId, "active cooking request ended without a meal");
      }
   }

   private static void reportCookStartFailure(IsoNPC var0, String var1, RecipeInspection var2) {
      String var3 = safeLower(var1);
      if (var3.contains("water")) {
         GibberishBridge.emit(var0, "cook.missing_water");
      } else {
         if (var2 != null) {
            for (String var5 : var2.missingIngredients()) {
               if (safeLower(var5).contains("water")) {
                  GibberishBridge.emit(var0, "cook.missing_water");
                  return;
               }
            }

            for (String var7 : var2.missingTools()) {
               if (isCookwareName(var7)) {
                  GibberishBridge.emit(var0, "cook.missing_cookware");
                  return;
               }
            }
         }

         if (isCookwareName(var3)) {
            GibberishBridge.emit(var0, "cook.missing_cookware");
         }
      }
   }

   private static boolean isCookwareName(String var0) {
      String var1 = safeLower(var0);
      return var1.contains("cookware")
         || var1.contains("pot")
         || var1.contains("pan")
         || var1.contains("skillet")
         || var1.contains("bowl")
         || var1.contains("roasting");
   }

   private static void reportCookReady(IsoNPC var0, SafehouseFoodSystem.CookPlan var1) {
      if (!var1.readyReported) {
         var1.readyReported = true;
         GibberishBridge.emit(var0, "cook.ready");
      }
   }

   private static void reportCookReturning(IsoNPC var0, SafehouseFoodSystem.CookPlan var1) {
      if (!var1.returningReported) {
         var1.returningReported = true;
         GibberishBridge.emit(var0, "cook.returning_output");
      }
   }

   private static SafehouseFoodSystem.ActiveCookRequest takeActiveCookRequest(IsoNPC var0) {
      return var0 != null ? ACTIVE_COOK_REQUESTS.remove(ownerKey(var0)) : null;
   }

   private static void startMealDelivery(IsoNPC var0, SafehouseFoodSystem.ActiveCookRequest var1, List<InventoryItem> var2, long var3) {
      if (var0 != null && var1 != null && var1.requiresDelivery()) {
         SafehouseFoodSystem.MealRequest var5 = var1.isNpcMealRequest() ? REQUESTS.get(var1.requesterNpcId) : null;
         if (!var1.isNpcMealRequest() || var5 != null && var1.orderId.equals(var5.requestId)) {
            Food var6 = null;
            if (var2 != null) {
               for (InventoryItem var8 : var2) {
                  if (var8 instanceof Food) {
                     Food var9 = (Food)var8;
                     if (isSafeFood(var9) && !(var9.getHungerChange() >= -0.001F)) {
                        var6 = var9;
                        if (var9.getContainer() == var0.getInventory()) {
                           break;
                        }
                     }
                  }
               }
            }

            boolean var13 = var6 != null && var6.getContainer() == var0.getInventory();
            FactionBase var14 = SafehouseManager.getInstance().getBaseForNPC(var0);
            FactionBase.StorageAssignment var15 = var6 != null && !var13 ? foodStorageForContainer(var14, var6.getContainer()) : null;
            NPCMoveTargets.Point var10 = var15 != null
               ? SafehouseStorageAccess.storagePoint(var0, var15)
               : (var13 ? new NPCMoveTargets.Point(var0.getX(), var0.getY(), NavGrid.levelOf(var0)) : null);
            if (var6 == null || !var13 && (var15 == null || var10 == null)) {
               if (var1.isNpcMealRequest()) {
                  cancelMealTicket(var1.orderId, "finished recipe had no deliverable stored serving");
               }

               if (var1.isDirectDelivery()) {
                  recordDirectDelivery(var0, var1.recipeId, false);
               }
            } else {
               if (var1.isDirectDelivery()) {
                  var6.getModData().rawset("npcfwDirectCookRecipe", var1.recipeId);
               }

               String var11 = var13 ? "" : foodItemKey(var15, var6);
               if (!var13 && !reserveFood(var0, var11, var3)) {
                  if (var1.isNpcMealRequest()) {
                     cancelMealTicket(var1.orderId, "finished serving could not be reserved for delivery");
                  }

                  if (var1.isDirectDelivery()) {
                     recordDirectDelivery(var0, var1.recipeId, false);
                  }
               } else {
                  SafehouseFoodSystem.MealDeliveryPlan var12 = new SafehouseFoodSystem.MealDeliveryPlan(
                     var1.orderId, var1.requesterNpcId, var1.recipeId, var6, var15, var10, var11, var1.directRecipient
                  );
                  var0.getBlackboard().set("safehouse.food.mealDeliveryPlan", var12);
                  var0.getTaskRunner().reset(var0);
                  if (var5 != null) {
                     var5.state = SafehouseFoodSystem.MealRequestState.DELIVERY;
                     var5.lastSeenMs = var3;
                  }

                  setTask(var0, "COOK_DELIVER_MEAL");
                  DebugLog.log(
                     "[NPCFW] "
                        + (var1.isDirectDelivery() ? "Ordered meal" : "Meal request=" + var1.orderId)
                        + " delivery started food="
                        + safeLower(var6.getFullType())
                  );
               }
            }
         }
      }
   }

   private static boolean tickMealDelivery(IsoNPC var0, FactionBase var1, SafehouseFoodSystem.MealDeliveryPlan var2, long var3) {
      if (var0 != null && var2 != null) {
         renewDeliveryReservation(var0, var2, var3);
         SafehouseFoodSystem.MealRequest var5 = var2.isDirectDelivery() ? null : REQUESTS.get(var2.requesterNpcId);
         var var6 = var2.isDirectDelivery() ? var2.directRecipient : NPCManager.getInstance().getNPC(var2.requesterNpcId);
         if (!var2.isDirectDelivery()
            || var6 == null
            || !var6.isAlive()
            || var6.getCurrentSquare() != null
            || var6 instanceof IsoNPC && !NPCManager.isPlayerFactionMember((IsoNPC)var6)) {
            if (var2.phase != SafehouseFoodSystem.DeliveryPhase.RETURN_MEAL
               && (
                  var2.isDirectDelivery()
                     ? !isValidDirectRecipient((IsoPlayer)var6)
                     : var5 == null
                        || !var2.orderId.equals(var5.requestId)
                        || !(var6 instanceof IsoNPC)
                        || !isValidMealRequester((IsoNPC)var6)
                        || SafehouseManager.getInstance().getBaseForNPC((IsoPlayer)var6) != var1
               )) {
               var2.phase = SafehouseFoodSystem.DeliveryPhase.RETURN_MEAL;
               var0.getTaskRunner().reset(var0);
               var2.pendingTask = null;
            }

            if (var2.pendingTask != null && !var2.pendingTask.isDone()) {
               setTask(var0, deliveryTaskName(var2));
               return true;
            } else {
               if (var2.pendingTask != null && var2.pendingTask.isDone()) {
                  if (var2.pendingTask.status != NPCTask.Status.COMPLETED) {
                     var2.attempts++;
                  }

                  var2.pendingTask = null;
               }

               if (var2.phase == SafehouseFoodSystem.DeliveryPhase.FETCH_MEAL) {
                  if (var2.food.getContainer() == var0.getInventory()) {
                     var2.phase = SafehouseFoodSystem.DeliveryPhase.APPROACH_REQUESTER;
                     var2.attempts = 0;
                     return true;
                  } else {
                     ItemContainer var10 = SafehouseStorageAccess.resolveStorage(var2.sourceStorage);
                     if (var10 == null || var2.food.getContainer() != var10) {
                        finishMealDelivery(var0, var2, false, "reserved serving disappeared");
                        return false;
                     } else if (NPCContainerAccess.canReachContainer(var0, var10)) {
                        if (!hasRunnableTask(var0)) {
                           NPCTask var11 = NPCItemTransferExecutor.takeFromContainer(var2.food, var10);
                           var0.getTaskRunner().addTask(var0, tagTask(var11, "SafehouseFood"));
                           var2.pendingTask = var11;
                        }

                        setTask(var0, "COOK_DELIVERY_FETCH");
                        return true;
                     } else {
                        NPCMoveTargets.Point var8 = SafehouseStorageAccess.storagePoint(var0, var2.sourceStorage);
                        if ((var8 == null || !queueDeliveryMove(var0, var2, var8)) && ++var2.attempts > 2) {
                           finishMealDelivery(var0, var2, false, "could not reach finished meal storage");
                           return false;
                        } else {
                           return true;
                        }
                     }
                  }
               } else if (var2.phase == SafehouseFoodSystem.DeliveryPhase.APPROACH_REQUESTER) {
                  if (var6 == null) {
                     var2.phase = SafehouseFoodSystem.DeliveryPhase.RETURN_MEAL;
                     return true;
                  } else if (charactersAreNear(var0, (IsoGameCharacter)var6, 2.7224998F)) {
                     if (var5 != null && var6 instanceof IsoNPC) {
                        ((IsoNPC)var6).getTaskRunner().reset((IsoNPC)var6);
                        var5.state = SafehouseFoodSystem.MealRequestState.HANDOFF;
                        var5.lastSeenMs = var3;
                        setTask((IsoNPC)var6, "WAIT_MEAL_DELIVERY");
                     }

                     NPCTask var9 = NPCItemTransferExecutor.giveToCharacter(var2.food, (IsoGameCharacter)var6);
                     var0.getTaskRunner().addTask(var0, tagTask(var9, "SafehouseFood"));
                     var2.pendingTask = var9;
                     var2.phase = SafehouseFoodSystem.DeliveryPhase.GIVE_MEAL;
                     setTask(var0, "COOK_GIVE_MEAL");
                     return true;
                  } else {
                     NPCMoveTargets.Point var7 = new NPCMoveTargets.Point(var6.getX(), var6.getY(), NavGrid.levelOf((IsoMovingObject)var6));
                     if (!queueDeliveryMove(var0, var2, var7) && ++var2.attempts > 4) {
                        var2.phase = SafehouseFoodSystem.DeliveryPhase.RETURN_MEAL;
                        var0.getTaskRunner().reset(var0);
                     }

                     var2.requesterTarget = var7;
                     setTask(var0, "COOK_DELIVER_MEAL");
                     return true;
                  }
               } else if (var2.phase != SafehouseFoodSystem.DeliveryPhase.GIVE_MEAL) {
                  return tickReturnUndeliveredMeal(var0, var1, var2);
               } else if (var6 != null && var2.food.getContainer() == var6.getInventory()) {
                  finishMealDelivery(var0, var2, true, "meal handed to requester");
                  return true;
               } else if (var2.food.getContainer() == var0.getInventory()) {
                  var2.phase = SafehouseFoodSystem.DeliveryPhase.APPROACH_REQUESTER;
                  if (var5 != null) {
                     var5.state = SafehouseFoodSystem.MealRequestState.DELIVERY;
                  }

                  return true;
               } else {
                  finishMealDelivery(var0, var2, false, "meal handoff failed");
                  return false;
               }
            }
         } else {
            setTask(var0, "COOK_WAITING_FOR_RECIPIENT");
            return true;
         }
      } else {
         return false;
      }
   }

   private static boolean tickReturnUndeliveredMeal(IsoNPC var0, FactionBase var1, SafehouseFoodSystem.MealDeliveryPlan var2) {
      ItemContainer var3 = var2.food.getContainer();
      if (var3 != var0.getInventory()) {
         finishMealDelivery(var0, var2, false, "request ended before delivery");
         return false;
      } else {
         FactionBase.StorageAssignment var4 = findFoodDestination(var2.food, var0, new NPCMoveTargets.Point(var0.getX(), var0.getY(), NavGrid.levelOf(var0)));
         ItemContainer var5 = SafehouseStorageAccess.resolveStorage(var4);
         NPCMoveTargets.Point var6 = SafehouseStorageAccess.storagePoint(var0, var4);
         if (var5 == null || var6 == null) {
            setTask(var0, "COOK_RETURN_MEAL_BLOCKED");
            return true;
         } else if (!NPCContainerAccess.canReachContainer(var0, var5)) {
            queueDeliveryMove(var0, var2, var6);
            setTask(var0, "COOK_RETURN_MEAL");
            return true;
         } else {
            if (!hasRunnableTask(var0)) {
               NPCTask var7 = NPCItemTransferExecutor.storeInContainer(var2.food, var5);
               NPCItemTransferExecutor.requireAssignedStorage(var7);
               var0.getTaskRunner().addTask(var0, tagTask(var7, "SafehouseFoodReturn"));
               var2.pendingTask = var7;
            }

            setTask(var0, "COOK_RETURN_MEAL");
            return true;
         }
      }
   }

   private static boolean queueDeliveryMove(IsoNPC var0, SafehouseFoodSystem.MealDeliveryPlan var1, NPCMoveTargets.Point var2) {
      if (var0 != null && var1 != null && var2 != null && !hasRunnableTask(var0)) {
         NPCTask var3 = NPCMoveTargets.moveToInteractionPoint(var2, "SafehouseFood");
         if (var3 == null) {
            return false;
         } else {
            NPCMoveTargets.markWalkOnly(var3);
            var0.getTaskRunner().addTask(var0, tagTask(var3, "SafehouseFoodReturn"));
            var1.pendingTask = var3;
            return true;
         }
      } else {
         return false;
      }
   }

   private static void finishMealDelivery(IsoNPC var0, SafehouseFoodSystem.MealDeliveryPlan var1, boolean var2, String var3) {
      if (var0 != null && var1 != null) {
         if (var2) {
            markSharedMeal(var1.food);
         }

         if (var1.isDirectDelivery()) {
            var1.food.getModData().rawset("npcfwDirectCookRecipe", null);
         }

         releaseDeliveryReservation(var0, var1);
         var0.getBlackboard().remove("safehouse.food.mealDeliveryPlan");
         var0.getTaskRunner().reset(var0);
         if (var1.isDirectDelivery()) {
            recordDirectDelivery(var0, var1.recipeId, var2);
            setTask(var0, var2 ? "COOK_MEAL_DELIVERED" : "COOK_DELIVERY_ENDED");
            DebugLog.log("[NPCFW] Ordered meal delivery=" + (var2 ? "completed" : "ended") + "; " + safeText(var3, ""));
         } else {
            SafehouseFoodSystem.MealRequest var4 = REQUESTS.get(var1.requesterNpcId);
            IsoNPC var5 = NPCManager.getInstance().getNPC(var1.requesterNpcId);
            if (var2 && var4 != null && var1.orderId.equals(var4.requestId) && var5 != null) {
               var4.state = SafehouseFoodSystem.MealRequestState.DELIVERED;
               var4.lastSeenMs = System.currentTimeMillis();
               SelfCareCoordinator.wakeForInventoryFood(var5);
               setTask(var5, "FOOD_EAT");
            } else {
               cancelMealTicket(var1.orderId, var3);
            }

            setTask(var0, var2 ? "COOK_MEAL_DELIVERED" : "COOK_DELIVERY_ENDED");
            notifyMealAvailabilityChanged();
            DebugLog.log("[NPCFW] Meal request=" + var1.orderId + " delivery=" + (var2 ? "completed" : "ended") + "; " + safeText(var3, ""));
         }
      }
   }

   private static void recordDirectDelivery(IsoNPC var0, String var1, boolean var2) {
      SafehouseFoodSystem.DirectDeliveryResult var3 = var0 != null ? DIRECT_DELIVERY_RESULTS.get(ownerKey(var0)) : null;
      if (var3 != null && var3.recipeId.equals(safeText(var1, ""))) {
         if (var2) {
            var3.delivered++;
         } else {
            var3.failed++;
         }

         checkpointDirectDelivery(var0, var1);
      }
   }

   private static void checkpointDirectDelivery(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null && var0.getNPCData().directOrder != null) {
         NPCDirectOrderState var2 = var0.getNPCData().directOrder;
         SafehouseFoodSystem.DirectDeliveryResult var3 = DIRECT_DELIVERY_RESULTS.get(ownerKey(var0));
         if (var2.proposal != null && var2.proposal.type == LLMActionProposal.Type.COOK && var3 != null && var3.recipeId.equals(safeText(var1, ""))) {
            var2.result = "COOK_PROGRESS:" + var3.delivered + ":" + var3.failed;
         }
      }
   }

   private static Food markedServing(ItemContainer var0, String var1) {
      if (var0 != null && var0.getItems() != null) {
         for (InventoryItem var3 : var0.getItems()) {
            if (var3 instanceof Food) {
               Object var4 = var3.getModData().rawget("npcfwDirectCookRecipe");
               if (var4 instanceof String && var1.equals(var4)) {
                  return (Food)var3;
               }
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static boolean clearMarkedServing(ItemContainer var0, String var1) {
      Food var2 = markedServing(var0, var1);
      if (var2 == null) {
         return false;
      } else {
         var2.getModData().rawset("npcfwDirectCookRecipe", null);
         return true;
      }
   }

   private static void renewDeliveryReservation(IsoNPC var0, SafehouseFoodSystem.MealDeliveryPlan var1, long var2) {
      if (var0 != null && var1 != null && !var1.reservationKey.isEmpty()) {
         String var4 = ownerKey(var0);
         SafehouseFoodSystem.Reservation var5 = RESERVATIONS.get(var1.reservationKey);
         if (var5 == null || var4.equals(var5.ownerKey)) {
            RESERVATIONS.put(var1.reservationKey, new SafehouseFoodSystem.Reservation(var4, var2 + 25000L));
         }
      }
   }

   private static void releaseDeliveryReservation(IsoNPC var0, SafehouseFoodSystem.MealDeliveryPlan var1) {
      if (var0 != null && var1 != null && !var1.reservationKey.isEmpty()) {
         SafehouseFoodSystem.Reservation var2 = RESERVATIONS.get(var1.reservationKey);
         if (var2 == null || ownerKey(var0).equals(var2.ownerKey)) {
            RESERVATIONS.remove(var1.reservationKey);
         }
      }
   }

   private static boolean isValidMealRequester(IsoNPC var0) {
      if (var0 != null
         && var0.getNPCData() != null
         && !var0.isDead()
         && !var0.isAsleep()
         && var0.getVehicle() == null
         && NPCManager.isBaseResident(var0.getNPCData())) {
         if (var0.getBlackboard() != null && var0.getBlackboard().getBool("inCombat", false)) {
            return false;
         } else {
            Stats var1 = var0.getStats();
            return var1 != null && var1.get(CharacterStat.HUNGER) >= 0.15F;
         }
      } else {
         return false;
      }
   }

   private static boolean isValidDirectRecipient(IsoPlayer var0) {
      return var0 != null && var0.isAlive() && var0.getCurrentSquare() != null && (!(var0 instanceof IsoNPC) || NPCManager.isPlayerFactionMember((IsoNPC)var0));
   }

   private static FactionBase.StorageAssignment foodStorageForContainer(FactionBase var0, ItemContainer var1) {
      if (var0 != null && var1 != null && var0.storageAssignments != null) {
         for (FactionBase.StorageAssignment var3 : var0.storageAssignments) {
            if (isFoodStorage(var3) && SafehouseStorageAccess.resolveStorage(var3) == var1) {
               return var3;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static String deliveryTaskName(SafehouseFoodSystem.MealDeliveryPlan var0) {
      if (var0 == null) {
         return "COOK_DELIVER_MEAL";
      } else if (var0.phase == SafehouseFoodSystem.DeliveryPhase.FETCH_MEAL) {
         return "COOK_DELIVERY_FETCH";
      } else if (var0.phase == SafehouseFoodSystem.DeliveryPhase.GIVE_MEAL) {
         return "COOK_GIVE_MEAL";
      } else {
         return var0.phase == SafehouseFoodSystem.DeliveryPhase.RETURN_MEAL ? "COOK_RETURN_MEAL" : "COOK_DELIVER_MEAL";
      }
   }

   private static void requeueActiveCookRequest(IsoNPC var0, String var1) {
      if (var0 != null) {
         SafehouseFoodSystem.ActiveCookRequest var2 = ACTIVE_COOK_REQUESTS.remove(ownerKey(var0));
         if (var2 != null && !var2.recipeId.isEmpty()) {
            String var3 = ownerKey(var0);
            ArrayList var4 = COOK_REQUESTS.computeIfAbsent(var3, var0x -> new ArrayList<>());
            SafehouseFoodSystem.CookRequest var5 = !var4.isEmpty() ? (SafehouseFoodSystem.CookRequest)var4.get(0) : null;
            if (!var2.requiresDelivery() && var5 != null && !var5.requiresDelivery() && var2.recipeId.equals(var5.recipeId)) {
               var5.quantity++;
            } else {
               var4.add(
                  0, new SafehouseFoodSystem.CookRequest(var2.recipeId, 1, System.currentTimeMillis(), var2.orderId, var2.requesterNpcId, var2.directRecipient)
               );
            }

            SafehouseFoodSystem.CookRequest var6 = (SafehouseFoodSystem.CookRequest)var4.get(0);
            var6.blockedReason = safeText(var1, NPCTranslation.text("IGUI_NPCFW_Cooking_WaitingRetryInterrupted", "Waiting to retry interrupted cooking."));
            if (var2.isNpcMealRequest()) {
               SafehouseFoodSystem.MealRequest var7 = REQUESTS.get(var2.requesterNpcId);
               if (var7 != null && var2.orderId.equals(var7.requestId)) {
                  var7.state = SafehouseFoodSystem.MealRequestState.QUEUED;
                  var7.lastSeenMs = System.currentTimeMillis();
               }
            }

            logCookRequest(var0, var2.recipeId, "returned active unit to queue; " + var6.blockedReason);
            notifyMealAvailabilityChanged();
         }
      }
   }

   private static boolean enqueueCookRequest(IsoNPC var0, String var1, int var2, long var3) {
      return enqueueCookRequest(var0, var1, var2, var3, null);
   }

   private static boolean enqueueCookRequest(IsoNPC var0, String var1, int var2, long var3, IsoPlayer var5) {
      if (var0 == null || var1 == null || var1.trim().isEmpty() || var2 <= 0) {
         return false;
      } else if (var2 > availableQueueUnits(var0, var3)) {
         return false;
      } else {
         String var6 = ownerKey(var0);
         ArrayList var7 = COOK_REQUESTS.get(var6);
         if (var7 == null) {
            var7 = new ArrayList();
            COOK_REQUESTS.put(var6, var7);
         }

         pruneCookQueue(var7, var3);
         String var8 = var1.trim();
         SafehouseFoodSystem.CookRequest var9 = !var7.isEmpty() ? (SafehouseFoodSystem.CookRequest)var7.get(var7.size() - 1) : null;
         if (var9 != null && !var9.requiresDelivery() && var5 == null && var8.equals(var9.recipeId)) {
            var9.quantity += var2;
            var9.blockedReason = "";
         } else {
            var7.add(new SafehouseFoodSystem.CookRequest(var8, var2, var3, "", "", var5));
         }

         notifyMealAvailabilityChanged();
         return true;
      }
   }

   private static boolean enqueueNpcMealRequest(IsoNPC var0, SafehouseFoodSystem.MealRequest var1, String var2, long var3) {
      if (var0 != null && var1 != null && var2 != null && !var2.trim().isEmpty()) {
         if (availableQueueUnits(var0, var3) >= 1 && !hasQueuedMealOrder(var1.requestId)) {
            ArrayList var5 = COOK_REQUESTS.computeIfAbsent(ownerKey(var0), var0x -> new ArrayList<>());
            pruneCookQueue(var5, var3);
            var5.add(new SafehouseFoodSystem.CookRequest(var2.trim(), 1, var3, var1.requestId, var1.npcId));
            var1.cookNpcId = ownerKey(var0);
            var1.recipeId = var2.trim();
            var1.state = SafehouseFoodSystem.MealRequestState.QUEUED;
            var1.blockedReason = "";
            var1.deferredAttempts = 0;
            var1.nextAttemptMs = 0L;
            var1.lastSeenMs = var3;
            notifyMealAvailabilityChanged();
            return true;
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean tryStartQueuedCookRequest(IsoNPC var0, FactionBase var1, long var2) {
      if (var0 != null && var1 != null && !hasActiveFoodWork(var0)) {
         ArrayList var4 = COOK_REQUESTS.get(ownerKey(var0));
         if (var4 == null) {
            return false;
         } else {
            while (!var4.isEmpty()) {
               pruneCookQueue(var4, var2);
               if (var4.isEmpty()) {
                  break;
               }

               SafehouseFoodSystem.CookRequest var5 = (SafehouseFoodSystem.CookRequest)var4.get(0);
               if (var5 != null) {
                  if (var2 - var5.lastAttemptMs < 2500L) {
                     return false;
                  }

                  var5.lastAttemptMs = var2;
                  SafehouseFoodSystem.CookRequestAvailability var6 = checkCookRequestAvailabilityNow(var0, var5.recipeId);
                  if (var6 != null && var6.available) {
                     if (startCookRequest(var0, var1, var5.recipeId, var2, "queued", var5)) {
                        var5.quantity--;
                        var5.attempts = 0;
                        var5.blockedReason = "";
                        if (var5.quantity <= 0) {
                           var4.remove(0);
                        }

                        removeCookQueueIfEmpty(var0);
                        notifyMealAvailabilityChanged();
                        return true;
                     }

                     var5.attempts++;
                     var5.blockedReason = NPCTranslation.text(
                        "IGUI_NPCFW_Cooking_RetryingAfterStateChange", "Retrying after the current cooking state changes."
                     );
                     return false;
                  }

                  String var7 = var6 != null ? var6.reason : NPCTranslation.text("IGUI_NPCFW_Cooking_WaitingResources", "Waiting for resources.");
                  if (!var7.equals(var5.blockedReason)) {
                     logCookRequest(var0, var5.recipeId, "queued request blocked; " + var7);
                  }

                  var5.blockedReason = var7;
                  return false;
               }

               var4.remove(0);
            }

            removeCookQueueIfEmpty(var0);
            return false;
         }
      } else {
         return false;
      }
   }

   private static boolean hasQueuedCookRequest(IsoNPC var0, long var1) {
      return queuedCookRequestCount(var0, var1) > 0;
   }

   private static int queuedCookRequestCount(IsoNPC var0, long var1) {
      if (var0 == null) {
         return 0;
      } else {
         ArrayList<SafehouseFoodSystem.CookRequest> var3 = COOK_REQUESTS.get(ownerKey(var0));
         if (var3 == null) {
            return 0;
         } else {
            pruneCookQueue(var3, var1);
            removeCookQueueIfEmpty(var0);
            int var4 = 0;

            for (SafehouseFoodSystem.CookRequest var6 : var3) {
               if (var6 != null) {
                  var4 += Math.max(0, var6.quantity);
               }
            }

            return var4;
         }
      }
   }

   private static int availableQueueUnits(IsoNPC var0, long var1) {
      return Math.max(0, 24 - queuedCookRequestCount(var0, var1));
   }

   private static void removeCookQueueIfEmpty(IsoNPC var0) {
      if (var0 != null) {
         ArrayList var1 = COOK_REQUESTS.get(ownerKey(var0));
         if (var1 != null && var1.isEmpty()) {
            COOK_REQUESTS.remove(ownerKey(var0));
         }
      }
   }

   private static void pruneCookQueue(ArrayList<SafehouseFoodSystem.CookRequest> var0, long var1) {
      if (var0 != null) {
         Iterator var3 = var0.iterator();

         while (var3.hasNext()) {
            SafehouseFoodSystem.CookRequest var4 = (SafehouseFoodSystem.CookRequest)var3.next();
            if (var4 == null || var4.quantity <= 0) {
               var3.remove();
            }
         }
      }
   }

   private static boolean tryStartPantryStock(IsoNPC var0, FactionBase var1, int var2, long var3) {
      if (var0 != null && var1 != null && !hasActiveFoodWork(var0)) {
         SafehouseFoodSystem.CookPlan var5 = findCookPlan(var0, var1, var2, var3);
         if (var5 == null) {
            return false;
         } else if (!reserveCookPlan(var0, var5, var3)) {
            return false;
         } else {
            clearPlan(var0);
            clearCookPlan(var0);
            var5.requestedRecipeId = "";
            clearMealRequest(var0);
            var0.getBlackboard().set("safehouse.food.cookPlan", var5);
            var0.getBlackboard().set("safehouse.food.cooldown", 0.0F);
            var0.getTaskRunner().reset(var0);
            setTask(var0, "COOK_STOCK_PANTRY");
            if (!queueCookMove(var0, var5, var5.sourcePoint, SafehouseFoodSystem.CookStep.MOVE_SOURCE)) {
               abandonCookPlan(var0, var5, "pantry stock move queue unavailable");
               return false;
            } else {
               beginActiveCookRequest(var0, "stock_pantry");
               DebugLog.log("[NPCFW] Pantry stock started: " + var5.debugKey());
               return true;
            }
         }
      } else {
         return false;
      }
   }

   public static boolean cancelQueuedCookRequest(IsoNPC var0, int var1) {
      if (var0 != null && var1 >= 1) {
         long var2 = System.currentTimeMillis();
         ArrayList var4 = COOK_REQUESTS.get(ownerKey(var0));
         if (var4 == null) {
            return false;
         } else {
            pruneCookQueue(var4, var2);
            int var5 = var1 - 1;
            if (var5 >= 0 && var5 < var4.size()) {
               SafehouseFoodSystem.CookRequest var6 = (SafehouseFoodSystem.CookRequest)var4.remove(var5);
               removeCookQueueIfEmpty(var0);
               if (var6 != null) {
                  logCookRequest(var0, var6.recipeId, "cancelled queued quantity=" + var6.quantity);
                  if (var6.isNpcMealRequest()) {
                     cancelMealTicket(var6.orderId, "cook queue request canceled");
                  }

                  notifyMealAvailabilityChanged();
               }

               return var6 != null;
            } else {
               return false;
            }
         }
      } else {
         return false;
      }
   }

   public static synchronized void cancelDirectDeliveries(IsoNPC var0, String var1) {
      if (var0 != null) {
         String var2 = ownerKey(var0);
         String var3 = var1 != null ? var1.trim() : "";
         var var4 = COOK_REQUESTS.get(var2);
         if (var4 != null) {
            var4.removeIf(var1x -> var1x != null && var1x.directRecipient != null && var3.equals(var1x.recipeId));
            removeCookQueueIfEmpty(var0);
         }

         SafehouseFoodSystem.ActiveCookRequest var5 = ACTIVE_COOK_REQUESTS.get(ownerKey(var0));
         if (var5 != null && var5.directRecipient != null && var3.equals(var5.recipeId)) {
            ACTIVE_COOK_REQUESTS.put(ownerKey(var0), new SafehouseFoodSystem.ActiveCookRequest(var5.recipeId, "", ""));
         }

         SafehouseFoodSystem.MealDeliveryPlan var6 = currentMealDelivery(var0);
         if (var6 != null && var6.directRecipient != null && var3.equals(var6.recipeId)) {
            var6.phase = SafehouseFoodSystem.DeliveryPhase.RETURN_MEAL;
            var6.pendingTask = null;
            var0.getTaskRunner().reset(var0);
         } else if (var6 == null) {
            Food var7 = markedServing(var0.getInventory(), var3);
            if (var7 != null) {
               SafehouseFoodSystem.MealDeliveryPlan var8 = new SafehouseFoodSystem.MealDeliveryPlan(
                  "", "", var3, var7, null, new NPCMoveTargets.Point(var0.getX(), var0.getY(), NavGrid.levelOf(var0)), "", var0
               );
               var8.phase = SafehouseFoodSystem.DeliveryPhase.RETURN_MEAL;
               var0.getBlackboard().set("safehouse.food.mealDeliveryPlan", var8);
               var0.getTaskRunner().reset(var0);
            }
         }

         DIRECT_DELIVERY_RESULTS.remove(var2);
         notifyMealAvailabilityChanged();
      }
   }

   static SafehouseFoodSystem.CookQueueView cookQueueView(IsoNPC var0) {
      SafehouseFoodSystem.CookQueueView var1 = new SafehouseFoodSystem.CookQueueView();
      if (var0 == null) {
         return var1;
      } else {
         SafehouseFoodSystem.CookPlan var2 = currentCookPlan(var0);
         SafehouseFoodSystem.FoodPlan var3 = currentPlan(var0);
         if (RECIPE_COOKING.hasActiveJob(var0)) {
            var1.active = true;
            var1.activeRequestId = RECIPE_COOKING.activeRequestId(var0);
            var1.activeState = RECIPE_COOKING.activeState(var0);
         } else if (var2 != null) {
            var1.active = true;
            var1.activeRequestId = safeText(var2.requestedRecipeId, "");
            var1.activeState = cookQueueState(var2);
         } else if (var3 != null) {
            var1.active = true;
            var1.activeState = NPCTranslation.text("IGUI_NPCFW_Cooking_ServingMeal", "Serving a meal");
         } else if (currentMealDelivery(var0) != null) {
            var1.active = true;
            var1.activeRequestId = currentMealDelivery(var0).recipeId;
            var1.activeState = NPCTranslation.text("IGUI_NPCFW_Cooking_DeliveringMeal", "Delivering requested meal");
         } else if (isCookingReturnActive(var0)) {
            var1.active = true;
            var1.activeState = NPCTranslation.text("IGUI_NPCFW_Cooking_ReturningSupplies", "Returning tools and unused ingredients");
         }

         long var4 = System.currentTimeMillis();
         ArrayList<SafehouseFoodSystem.CookRequest> var6 = COOK_REQUESTS.get(ownerKey(var0));
         if (var6 != null) {
            pruneCookQueue(var6, var4);

            for (SafehouseFoodSystem.CookRequest var8 : var6) {
               if (var8 != null && var8.quantity > 0) {
                  var1.entries.add(new SafehouseFoodSystem.CookQueueEntryView(var8.recipeId, var8.quantity, var8.blockedReason));
                  var1.queuedUnits = var1.queuedUnits + var8.quantity;
               }
            }
         }

         return var1;
      }
   }

   private static String cookQueueState(SafehouseFoodSystem.CookPlan var0) {
      if (var0 != null && var0.phase != null) {
         switch (var0.phase) {
            case FETCH:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_FetchingFood", "Fetching food");
            case LOAD_STATION:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_LoadingStation", "Loading cooking station");
            case WAIT_STATION:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_CookingAtStation", "Cooking at station");
            case UNLOAD_STATION:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_CollectingCookedFood", "Collecting cooked food");
            case STORE_READY:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_StoringFinishedFood", "Storing finished food");
            default:
               return NPCTranslation.text("IGUI_NPCFW_Cooking_FinishingCooking", "Finishing cooking");
         }
      } else {
         return NPCTranslation.text("IGUI_NPCFW_Common_Cooking", "Cooking");
      }
   }

   private static void deferMealRequest(IsoNPC var0, SafehouseFoodSystem.MealRequest var1, float var2, String var3, long var4) {
      if (var1 != null) {
         String var6 = safeLower(var3);
         if (var0 != null && var6.contains("storage") && (var6.contains("reach") || var6.contains("path"))) {
            GibberishBridge.emit(var0, "Needs|Assigned food source cannot be reached");
         }

         if (var0 != null && var0.getBlackboard() != null) {
            var0.getBlackboard().remove("safehouse.food.mealSearchPlan");
         }

         if (var0 != null && var0.getNPCData() != null && SafehouseJob.fromString(var0.getNPCData().safehouseJob) == SafehouseJob.NONE) {
            setTask(var0, "IDLE");
         }

         var1.state = SafehouseFoodSystem.MealRequestState.DEFERRED;
         var1.hunger = var2;
         var1.emergency = var2 >= 0.45F;
         var1.contactAttempts = 0;
         var1.cookNpcId = "";
         var1.recipeId = "";
         var1.lastSeenMs = var4;
         var1.deferredAttempts++;
         var1.deferredHungerTier = mealHungerTier(var2);
         var1.observedAvailabilityRevision = mealAvailabilityRevision;
         var1.revisionRetryAfterMs = var4 + 10000L;
         var1.nextAttemptMs = var4 + mealRetryDelayMsForAttempt(var1.deferredAttempts);
         String var7 = safeText(var3, NPCTranslation.text("IGUI_NPCFW_Cooking_MealResourcesUnavailable", "Meal resources are currently unavailable."));
         if (!var7.equals(var1.blockedReason)) {
            var1.blockedReason = var7;
            DebugLog.log(
               "[NPCFW] Meal request=" + var1.requestId + " deferred; " + var7 + " retry=" + mealRetryDelayMsForAttempt(var1.deferredAttempts) / 1000L + "s"
            );
         }
      }
   }

   private static boolean shouldRetryDeferredMeal(SafehouseFoodSystem.MealRequest var0, float var1, long var2) {
      if (var0 != null && var0.state == SafehouseFoodSystem.MealRequestState.DEFERRED) {
         if (mealHungerTier(var1) > var0.deferredHungerTier) {
            return true;
         } else {
            return var0.observedAvailabilityRevision != mealAvailabilityRevision && var2 >= var0.revisionRetryAfterMs ? true : var2 >= var0.nextAttemptMs;
         }
      } else {
         return false;
      }
   }

   static long mealRetryDelayMsForAttempt(int var0) {
      int var1 = Math.max(0, Math.min(2, var0 - 1));
      long var2 = 30000L << var1;
      return Math.min(120000L, var2);
   }

   private static int mealHungerTier(float var0) {
      if (var0 >= 0.75F) {
         return 3;
      } else if (var0 >= 0.45F) {
         return 2;
      } else {
         return var0 >= 0.15F ? 1 : 0;
      }
   }

   public static void notifyMealAvailabilityChanged() {
      mealAvailabilityRevision = mealAvailabilityRevision == Long.MAX_VALUE ? 1L : mealAvailabilityRevision + 1L;
   }

   private static void refreshKitchenAvailabilityRevision(FactionBase var0, long var1) {
      if (var0 != null) {
         SafehouseFoodSystem.KitchenProbe var3 = KITCHENS.computeIfAbsent(var0, var0x -> new SafehouseFoodSystem.KitchenProbe());
         if (var1 - var3.lastKitchenProbeMs >= 5000L) {
            var3.lastKitchenProbeMs = var1;
            int var4 = kitchenAvailabilitySignature(var0);
            if (!var3.kitchenSignatureInitialized) {
               var3.kitchenSignatureInitialized = true;
               var3.lastKitchenSignature = var4;
            } else {
               if (var4 != var3.lastKitchenSignature) {
                  var3.lastKitchenSignature = var4;
                  notifyMealAvailabilityChanged();
               }
            }
         }
      }
   }

   private static int kitchenAvailabilitySignature(FactionBase var0) {
      int var1 = 17;
      if (var0 == null) {
         return var1;
      } else {
         int var2 = 0;
         IdentityHashMap var3 = new IdentityHashMap();
         if (var0.storageAssignments != null) {
            for (FactionBase.StorageAssignment var5 : var0.storageAssignments) {
               var1 = mixSignature(var1, var5 != null ? safeText(var5.key, "").hashCode() : 0);
               var1 = mixSignature(var1, var5 != null ? safeText(var5.role, "").hashCode() : 0);
               ItemContainer var6 = SafehouseStorageAccess.resolveStorage(var5);
               var1 = mixSignature(var1, var6 != null ? 1 : 0);
               var2 += inventoryAvailabilitySignature(var6, var3, 0);
            }
         }

         if (var0.waterSources != null) {
            for (FactionBase.WaterSourceAssignment var17 : var0.waterSources) {
               if (SafehouseWaterSourceAccess.allows(var17, SafehouseWaterSourceAccess.Usage.COOKING)) {
                  IsoObject var19 = SafehouseWaterSourceAccess.resolveSource(var17);
                  var1 = mixSignature(var1, System.identityHashCode(var19));

                  try {
                     var1 = mixSignature(var1, var19 != null ? Float.floatToIntBits(var19.getFluidAmount()) : 0);
                  } catch (Throwable var9) {
                  }
               }
            }
         }

         for (IsoNPC var18 : new ArrayList<>(NPCManager.getInstance().getPhasedInNPCs())) {
            if (isAssignedCook(var18) && SafehouseManager.getInstance().getBaseForNPC(var18) == var0) {
               var1 = mixSignature(var1, ownerKey(var18).hashCode());
               var1 = mixSignature(var1, isAvailableCook(var18) ? 1 : 0);
               var2 += inventoryAvailabilitySignature(var18.getInventory(), var3, 0);
               ArrayList<SafehouseFoodSystem.CookRequest> var20 = COOK_REQUESTS.get(ownerKey(var18));
               if (var20 != null) {
                  for (SafehouseFoodSystem.CookRequest var8 : var20) {
                     if (var8 != null) {
                        var1 = mixSignature(var1, safeText(var8.recipeId, "").hashCode());
                        var1 = mixSignature(var1, var8.quantity);
                     }
                  }
               }

               var1 = mixSignature(var1, RECIPE_COOKING.hasActiveJob(var18) ? 1 : 0);
            }
         }

         return mixSignature(var1, var2);
      }
   }

   private static int inventoryAvailabilitySignature(ItemContainer var0, IdentityHashMap<InventoryItem, Boolean> var1, int var2) {
      if (var0 != null && var1 != null && var2 <= 6) {
         int var3 = 0;
         if (var0.getItems() == null) {
            return var3;
         } else {
            for (InventoryItem var5 : new ArrayList<>(var0.getItems())) {
               if (var5 != null && var5.getContainer() == var0 && var1.put(var5, Boolean.TRUE) == null) {
                  int var6 = 17;
                  var6 = mixSignature(var6, System.identityHashCode(var5));
                  var6 = mixSignature(var6, safeText(var5.getFullType(), "").hashCode());

                  try {
                     var6 = mixSignature(var6, Float.floatToIntBits(var5.getCurrentUses()));
                  } catch (Throwable var13) {
                  }

                  try {
                     if (var5.getFluidContainer() != null) {
                        var6 = mixSignature(var6, Float.floatToIntBits(var5.getFluidContainer().getAmount()));
                     }
                  } catch (Throwable var12) {
                  }

                  if (var5 instanceof Food) {
                     Food var7 = (Food)var5;

                     try {
                        var6 = mixSignature(var6, var7.isCooked() ? 1 : 0);
                     } catch (Throwable var11) {
                     }

                     try {
                        var6 = mixSignature(var6, var7.isRotten() ? 1 : 0);
                     } catch (Throwable var10) {
                     }

                     try {
                        var6 = mixSignature(var6, var7.isBurnt() ? 1 : 0);
                     } catch (Throwable var9) {
                     }
                  }

                  var3 += Integer.rotateLeft(var6, System.identityHashCode(var5) & 15);
                  if (var5 instanceof InventoryContainer) {
                     var3 += inventoryAvailabilitySignature(((InventoryContainer)var5).getInventory(), var1, var2 + 1);
                  }
               }
            }

            return var3;
         }
      } else {
         return 0;
      }
   }

   private static int mixSignature(int var0, int var1) {
      return var0 * 31 + var1;
   }

   private static SafehouseFoodSystem.MealRequest registerMealRequest(IsoNPC var0, float var1, boolean var2, long var3) {
      String var5 = ownerKey(var0);
      SafehouseFoodSystem.MealRequest var6 = REQUESTS.get(var5);
      if (var6 == null) {
         var6 = new SafehouseFoodSystem.MealRequest("meal-" + ++nextMealOrderId, var5);
         REQUESTS.put(var5, var6);
      }

      var6.hunger = var1;
      var6.emergency = var2;
      var6.lastSeenMs = var3;
      return var6;
   }

   private static void clearMealRequest(IsoNPC var0) {
      SafehouseFoodSystem.MealRequest var1 = REQUESTS.get(ownerKey(var0));
      if (var1 != null) {
         if (var1.state == SafehouseFoodSystem.MealRequestState.DELIVERED) {
            REQUESTS.remove(ownerKey(var0));
            notifyMealAvailabilityChanged();
            DebugLog.log("[NPCFW] Meal request=" + var1.requestId + " completed; delivered meal no longer needed");
         } else {
            cancelMealTicket(var1.requestId, "meal need resolved");
         }
      }
   }

   private static int pendingRequestCount(FactionBase var0, long var1) {
      int var3 = 0;

      for (SafehouseFoodSystem.MealRequest var5 : REQUESTS.values()) {
         if (var5 != null
            && var0 != null
            && SafehouseManager.getInstance().getBaseForNPC(NPCManager.getInstance().getNPCData(var5.npcId)) == var0
            && var5.state != SafehouseFoodSystem.MealRequestState.CANCELED
            && var5.state != SafehouseFoodSystem.MealRequestState.DEFERRED
            && var5.state != SafehouseFoodSystem.MealRequestState.DELIVERED
            && var1 - var5.lastSeenMs <= 90000L) {
            var3++;
         }
      }

      return var3;
   }

   private static boolean hasQueuedMealOrder(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         for (ArrayList<SafehouseFoodSystem.CookRequest> var2 : COOK_REQUESTS.values()) {
            if (var2 != null) {
               for (SafehouseFoodSystem.CookRequest var4 : var2) {
                  if (var4 != null && var0.equals(var4.orderId)) {
                     return true;
                  }
               }
            }
         }

         for (SafehouseFoodSystem.ActiveCookRequest var6 : ACTIVE_COOK_REQUESTS.values()) {
            if (var6 != null && var0.equals(var6.orderId)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static void cancelMealTicket(String var0, String var1) {
      if (var0 != null && !var0.isEmpty()) {
         Iterator var2 = REQUESTS.entrySet().iterator();

         while (var2.hasNext()) {
            Entry var3 = (Entry)var2.next();
            SafehouseFoodSystem.MealRequest var4 = (SafehouseFoodSystem.MealRequest)var3.getValue();
            if (var4 != null && var0.equals(var4.requestId)) {
               var4.state = SafehouseFoodSystem.MealRequestState.CANCELED;
               var2.remove();
               break;
            }
         }

         for (ArrayList var10 : COOK_REQUESTS.values()) {
            if (var10 != null) {
               Iterator var5 = var10.iterator();

               while (var5.hasNext()) {
                  SafehouseFoodSystem.CookRequest var6 = (SafehouseFoodSystem.CookRequest)var5.next();
                  if (var6 != null && var0.equals(var6.orderId)) {
                     var5.remove();
                  }
               }
            }
         }

         for (Entry var11 : ACTIVE_COOK_REQUESTS.entrySet()) {
            SafehouseFoodSystem.ActiveCookRequest var13 = (SafehouseFoodSystem.ActiveCookRequest)var11.getValue();
            if (var13 != null && var0.equals(var13.orderId)) {
               var11.setValue(new SafehouseFoodSystem.ActiveCookRequest(var13.recipeId, "", ""));
            }
         }

         for (IsoNPC var12 : new ArrayList<>(NPCManager.getInstance().getPhasedInNPCs())) {
            SafehouseFoodSystem.MealDeliveryPlan var14 = currentMealDelivery(var12);
            if (var14 != null && var0.equals(var14.orderId)) {
               var14.phase = SafehouseFoodSystem.DeliveryPhase.RETURN_MEAL;
               if (var12.getTaskRunner() != null) {
                  var12.getTaskRunner().reset(var12);
               }

               var14.pendingTask = null;
            }
         }

         notifyMealAvailabilityChanged();
         DebugLog.log("[NPCFW] Meal request=" + var0 + " canceled; " + safeText(var1, "no longer needed"));
      }
   }

   private static void housekeep(long var0) {
      if (var0 - lastHousekeepingMs >= 5000L) {
         lastHousekeepingMs = var0;
         Iterator var2 = RESERVATIONS.entrySet().iterator();

         while (var2.hasNext()) {
            Entry var3 = (Entry)var2.next();
            SafehouseFoodSystem.Reservation var4 = (SafehouseFoodSystem.Reservation)var3.getValue();
            if (var4 == null || var4.expiresAtMs <= var0) {
               var2.remove();
            }
         }

         ArrayList<String> var8 = new ArrayList();
         Iterator var9 = REQUESTS.entrySet().iterator();

         while (var9.hasNext()) {
            Entry var5 = (Entry)var9.next();
            SafehouseFoodSystem.MealRequest var6 = (SafehouseFoodSystem.MealRequest)var5.getValue();
            if (var6 == null) {
               var9.remove();
            } else if (var0 - var6.lastSeenMs > 90000L) {
               var8.add(var6.requestId);
            }
         }

         for (String var12 : var8) {
            cancelMealTicket(var12, "requester unavailable");
         }

         Iterator var11 = COOK_REQUESTS.entrySet().iterator();

         while (var11.hasNext()) {
            Entry var13 = (Entry)var11.next();
            ArrayList var7 = (ArrayList)var13.getValue();
            pruneCookQueue(var7, var0);
            if (var7 == null || var7.isEmpty()) {
               var11.remove();
            }
         }
      }
   }

   private static String foodItemKey(FactionBase.StorageAssignment var0, InventoryItem var1) {
      return "food:" + SafehouseStorageAccess.storageKey(var0) + ":" + itemIdentityKey(var1);
   }

   private static String itemIdentityKey(InventoryItem var0) {
      return var0 == null ? "null" : safeLower(var0.getFullType()) + ":" + System.identityHashCode(var0);
   }

   private static String ownerKey(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null && var0.getNPCData().npcId != null) {
         return var0.getNPCData().npcId;
      } else {
         return var0 != null ? "npc@" + System.identityHashCode(var0) : "unknown";
      }
   }

   private static void setTask(IsoNPC var0, String var1) {
      if (var0 != null && var0.getNPCData() != null) {
         var0.getNPCData().currentSafehouseTask = var1;
      }
   }

   private static void logCookRequest(IsoNPC var0, String var1, String var2) {
      DebugLog.log("[NPCFW] Cook request npc=" + ownerKey(var0) + " recipe=" + safeLower(var1) + " " + (var2 != null ? var2 : ""));
   }

   private static String activeTaskDebug(IsoNPC var0) {
      if (var0 != null && var0.getTaskRunner() != null) {
         NPCTask var1 = var0.getTaskRunner().getActiveTask();
         int var2 = var0.getTaskRunner().getTaskQueue().size();
         return var1 == null ? "none/" + var2 : var1.type + ":" + var1.status + "/" + var2;
      } else {
         return "none";
      }
   }

   private static String pointDebug(NPCMoveTargets.Point var0) {
      return var0 == null ? "null" : var0.x + "," + var0.y + "," + var0.z;
   }

   private static String containerDebug(ItemContainer var0, IsoNPC var1) {
      if (var0 == null) {
         return "null";
      } else if (var1 != null && var0 == var1.getInventory()) {
         return "npcInventory";
      } else {
         String var2 = "";

         try {
            var2 = var0.getType();
         } catch (Throwable var6) {
         }

         String var3 = "";

         try {
            IsoObject var4 = var0.getParent();
            if (var4 != null) {
               var3 = safeDebug(var4.getName());
               if (var3.isEmpty()) {
                  var3 = safeDebug(var4.getSpriteName());
               }
            }
         } catch (Throwable var5) {
         }

         return safeDebug(var2) + "@" + System.identityHashCode(var0) + (!var3.isEmpty() ? ":" + var3 : "");
      }
   }

   private static String itemContainerDebug(InventoryItem var0, IsoNPC var1) {
      return var0 != null ? containerDebug(var0.getContainer(), var1) : "null";
   }

   private static String inventoryRoomDebug(IsoNPC var0, InventoryItem var1) {
      if (var0 != null && var0.getInventory() != null && var1 != null) {
         try {
            return Boolean.toString(var0.getInventory().hasRoomFor(var0, var1));
         } catch (Throwable var3) {
            return "error:" + safeDebug(var3.getMessage());
         }
      } else {
         return "unknown";
      }
   }

   private static String safeDebug(String var0) {
      return var0 == null ? "" : var0.replace('\n', ' ').replace('\r', ' ').trim();
   }

   private static String describeActiveFoodWork(IsoNPC var0) {
      if (currentPlan(var0) != null) {
         return "active food plan";
      } else if (currentCookPlan(var0) != null) {
         return "active cook plan";
      } else if (RECIPE_COOKING.hasActiveJob(var0)) {
         return "active recipe job";
      } else if (var0 != null && var0.getTaskRunner() != null) {
         NPCTask var1 = var0.getTaskRunner().getActiveTask();
         int var2 = var0.getTaskRunner().getTaskQueue().size();
         return var1 != null && !var1.isDone()
            ? "active task=" + var1.type + " source=" + var1.getExtraString("source", "") + " queued=" + var2
            : "queued tasks=" + var2;
      } else {
         return "task runner unavailable";
      }
   }

   private static String describeCookRequestFailure(IsoNPC var0, FactionBase var1, String var2, long var3) {
      if (var1 == null) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_NoPlayerSafehouse", "No player safehouse is available.");
      } else if (var2 == null || var2.trim().isEmpty()) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_EmptyRecipeId", "No recipe was selected.");
      } else if (var2.startsWith("COOK_ITEM:")) {
         return describeDirectCookFailure(var0, var1, var2.substring("COOK_ITEM:".length()), var3);
      } else {
         RecipeInspection var5 = RECIPE_COOKING.inspect(var0, var1, var2, var3);
         return var5 != null ? safeText(var5.blockedReason, var5.statusLabel) : NPCTranslation.text("IGUI_NPCFW_Cooking_RecipeNotFound", "Recipe not found.");
      }
   }

   private static String describeDirectCookFailure(IsoNPC var0, FactionBase var1, String var2, long var3) {
      String var5 = safeLower(var2);
      int var6 = 0;
      int var7 = 0;
      int var8 = 0;

      for (FactionBase.StorageAssignment var10 : var1.storageAssignments) {
         if (isFoodStorage(var10)) {
            ItemContainer var11 = SafehouseStorageAccess.resolveStorage(var10);
            if (var11 != null && var11.getItems() != null) {
               for (InventoryItem var13 : containerTreeItems(var11)) {
                  if (var13 instanceof Food && var13.getContainer() != null && var5.equals(safeLower(var13.getFullType()))) {
                     var6++;
                     if (needsCookingWork(classifyFood((Food)var13))) {
                        var7++;
                     }

                     if (isReservedByOther(var0, foodItemKey(var10, var13), var3)) {
                        var8++;
                     }
                  }
               }
            }
         }
      }

      return NPCTranslation.text(
         "IGUI_NPCFW_Cooking_DirectUnavailableDetails",
         "Direct cooking is unavailable: %1 found, %2 need cooking, %3 reserved, %4 stations.",
         var6,
         var7,
         var8,
         cookingStationCount(var1)
      );
   }

   private static int cookingStationCount(FactionBase var0) {
      if (var0 != null && var0.storageAssignments != null) {
         int var1 = 0;

         for (FactionBase.StorageAssignment var3 : var0.storageAssignments) {
            if (SafehouseStorageAccess.hasRole(var3, "COOKING") && SafehouseStorageAccess.resolveStorage(var3) != null) {
               var1++;
            }
         }

         return var1;
      } else {
         return 0;
      }
   }

   private static void setFoodIdle(IsoNPC var0) {
      if (var0 != null && var0.getNPCData() != null) {
         String var1 = var0.getNPCData().currentSafehouseTask;
         if (var1 == null || var1.startsWith("FOOD_") || var1.startsWith("WAIT_MEAL") || var1.startsWith("COOK_")) {
            var0.getNPCData().currentSafehouseTask = "IDLE";
         }
      }
   }

   private static String safeLower(String var0) {
      return var0 != null ? var0.toLowerCase(Locale.ROOT) : "";
   }

   private static String safeText(String var0, String var1) {
      return var0 != null && !var0.trim().isEmpty() ? var0.trim() : var1;
   }

   private static boolean containsIgnoreCase(List<String> var0, String var1) {
      if (var0 != null && var1 != null) {
         for (String var3 : var0) {
            if (var1.equalsIgnoreCase(var3)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static final class ActiveCookRequest {
      final String recipeId;
      final String orderId;
      final String requesterNpcId;
      final IsoPlayer directRecipient;

      ActiveCookRequest(String var1, String var2, String var3) {
         this(var1, var2, var3, null);
      }

      ActiveCookRequest(String var1, String var2, String var3, IsoPlayer var4) {
         this.recipeId = var1 != null ? var1.trim() : "";
         this.orderId = SafehouseFoodSystem.safeText(var2, "");
         this.requesterNpcId = SafehouseFoodSystem.safeText(var3, "");
         this.directRecipient = var4;
      }

      boolean isNpcMealRequest() {
         return !this.orderId.isEmpty() && !this.requesterNpcId.isEmpty();
      }

      boolean isDirectDelivery() {
         return this.directRecipient != null;
      }

      boolean requiresDelivery() {
         return this.isNpcMealRequest() || this.isDirectDelivery();
      }
   }

   private static final class AutomaticCookAssessment {
      final SafehouseFoodSystem.AutomaticCookChoice choice;
      final String blockedReason;

      AutomaticCookAssessment(SafehouseFoodSystem.AutomaticCookChoice var1, String var2) {
         this.choice = var1;
         this.blockedReason = SafehouseFoodSystem.safeText(var2, "");
      }
   }

   private static final class AutomaticCookChoice {
      final IsoNPC cook;
      final String requestId;
      final String label;
      final int score;

      AutomaticCookChoice(IsoNPC var1, RecipeInspection var2) {
         this(
            var1,
            var2 != null ? var2.id : "",
            var2 != null ? SafehouseFoodSystem.safeText(var2.name, var2.outputName) : "",
            SafehouseFoodSystem.automaticMealScore(var2)
         );
      }

      AutomaticCookChoice(IsoNPC var1, String var2, String var3, int var4) {
         this.cook = var1;
         this.requestId = SafehouseFoodSystem.safeText(var2, "");
         this.label = SafehouseFoodSystem.safeText(var3, this.requestId);
         this.score = var4;
      }
   }

   private static final class AutomaticDirectAssessment {
      final SafehouseFoodSystem.AutomaticCookChoice choice;
      final String blockedReason;

      AutomaticDirectAssessment(SafehouseFoodSystem.AutomaticCookChoice var1, String var2) {
         this.choice = var1;
         this.blockedReason = SafehouseFoodSystem.safeText(var2, "");
      }
   }

   private static final class CookEntry {
      final ItemContainer sourceContainer;
      final Food food;
      final SafehouseFoodSystem.FoodCategory originalCategory;
      final String reservationKey;
      boolean loadedStation;
      boolean completed;
      boolean skipped;

      CookEntry(ItemContainer var1, Food var2, SafehouseFoodSystem.FoodCategory var3, String var4) {
         this.sourceContainer = var1;
         this.food = var2;
         this.originalCategory = var3;
         this.reservationKey = var4;
      }

      boolean isReady() {
         return SafehouseFoodSystem.isCookReady(this.food, this.originalCategory);
      }
   }

   private static enum CookPhase {
      FETCH,
      LOAD_STATION,
      WAIT_STATION,
      UNLOAD_STATION,
      STORE_READY,
      DONE;
   }

   private static final class CookPlan {
      final FactionBase.StorageAssignment sourceStorage;
      final FactionBase.StorageAssignment stationStorage;
      FactionBase.StorageAssignment returnStorage;
      final ArrayList<SafehouseFoodSystem.CookEntry> entries = new ArrayList<>();
      NPCMoveTargets.Point sourcePoint;
      NPCMoveTargets.Point stationPoint;
      NPCMoveTargets.Point returnPoint;
      SafehouseFoodSystem.CookPhase phase = SafehouseFoodSystem.CookPhase.FETCH;
      SafehouseFoodSystem.CookStep pendingStep = SafehouseFoodSystem.CookStep.NONE;
      SafehouseFoodSystem.CookEntry pendingStepEntry;
      SafehouseFoodSystem.CookEntry activeEntry;
      int stepAttempts;
      boolean checkedStationInitialState;
      boolean stationWasActive;
      boolean activatedStation;
      ItemContainer heatedStation;
      boolean paused;
      boolean cleanupOnly;
      boolean ruined;
      boolean failureReported;
      boolean readyReported;
      boolean returningReported;
      String requestedRecipeId;
      long stationLastCheckMs;
      long stationLastProgressMs;
      float stationProgress = Float.NEGATIVE_INFINITY;

      CookPlan(FactionBase.StorageAssignment var1, FactionBase.StorageAssignment var2, NPCMoveTargets.Point var3, NPCMoveTargets.Point var4) {
         this.sourceStorage = var1;
         this.stationStorage = var2;
         this.sourcePoint = var3;
         this.stationPoint = var4;
         this.returnStorage = var1;
         this.returnPoint = var3;
      }

      void markStep(SafehouseFoodSystem.CookStep var1) {
         if (this.pendingStep == var1 && this.pendingStepEntry == this.activeEntry) {
            this.stepAttempts++;
         } else {
            this.pendingStep = var1;
            this.pendingStepEntry = this.activeEntry;
            this.stepAttempts = 1;
         }
      }

      void clearStep(SafehouseFoodSystem.CookStep var1) {
         if (this.pendingStep == var1) {
            this.pendingStep = SafehouseFoodSystem.CookStep.NONE;
            this.pendingStepEntry = null;
            this.stepAttempts = 0;
         }
      }

      void pauseForInterruption() {
         this.paused = true;
         this.pendingStep = SafehouseFoodSystem.CookStep.NONE;
         this.pendingStepEntry = null;
         this.activeEntry = null;
         this.stepAttempts = 0;
         this.stationLastCheckMs = 0L;
      }

      void resumeAfterInterruption() {
         this.paused = false;
         this.stationLastCheckMs = 0L;
      }

      boolean stepFailed(SafehouseFoodSystem.CookStep var1, int var2, IsoNPC var3) {
         return this.pendingStep == var1
            && this.pendingStepEntry == this.activeEntry
            && this.stepAttempts >= var2
            && !SafehouseFoodSystem.hasRunnableTask(var3);
      }

      boolean isValid(IsoNPC var1) {
         if (this.sourceStorage != null
            && this.stationStorage != null
            && !this.entries.isEmpty()
            && this.sourcePoint != null
            && this.stationPoint != null
            && this.returnPoint != null) {
            ItemContainer var2 = SafehouseStorageAccess.resolveStorage(this.sourceStorage);
            ItemContainer var3 = SafehouseStorageAccess.resolveStorage(this.stationStorage);
            ItemContainer var4 = SafehouseStorageAccess.resolveStorage(this.returnStorage);
            if (var2 != null && var3 != null) {
               for (SafehouseFoodSystem.CookEntry var6 : this.entries) {
                  if (var6 != null && !var6.skipped && !var6.completed && var6.food != null) {
                     ItemContainer var7 = var6.food.getContainer();
                     if (var7 == var6.sourceContainer && SafehouseFoodSystem.containsContainerTree(var2, var6.sourceContainer, 0)
                        || var7 == var3
                        || var7 == var4
                        || var1 != null && var7 == var1.getInventory()) {
                        return true;
                     }
                  }
               }

               return false;
            } else {
               return false;
            }
         } else {
            return false;
         }
      }

      boolean contains(Food var1) {
         if (var1 == null) {
            return false;
         } else {
            for (SafehouseFoodSystem.CookEntry var3 : this.entries) {
               if (var3 != null && var3.food == var1) {
                  return true;
               }
            }

            return false;
         }
      }

      void refresh(IsoNPC var1, ItemContainer var2, ItemContainer var3) {
         ItemContainer var4 = var1 != null ? var1.getInventory() : null;
         ItemContainer var5 = SafehouseStorageAccess.resolveStorage(this.returnStorage);

         for (SafehouseFoodSystem.CookEntry var7 : this.entries) {
            if (var7 != null && !var7.completed && !var7.skipped) {
               if (var7.food != null && (this.cleanupOnly || !SafehouseFoodSystem.isUnsafeCookResult(var7.food))) {
                  ItemContainer var8 = var7.food.getContainer();
                  if (var3 != null && var8 == var3) {
                     var7.loadedStation = true;
                  } else if (var2 == null
                     || var8 != var7.sourceContainer
                     || !SafehouseFoodSystem.containsContainerTree(var2, var7.sourceContainer, 0)
                     || !var7.loadedStation
                     || !this.cleanupOnly && !var7.isReady()) {
                     if (var5 == null || var8 != var5 || !var7.loadedStation || !this.cleanupOnly && !var7.isReady()) {
                        if ((var8 != var7.sourceContainer || !SafehouseFoodSystem.containsContainerTree(var2, var7.sourceContainer, 0))
                           && var8 != var3
                           && var8 != var5
                           && var8 != var4) {
                           var7.skipped = true;
                        }
                     } else {
                        var7.completed = true;
                     }
                  } else {
                     var7.completed = true;
                  }
               } else {
                  if (var7.food != null) {
                     this.ruined = true;
                  }

                  var7.skipped = true;
               }
            }
         }
      }

      boolean hasOpenEntries() {
         for (SafehouseFoodSystem.CookEntry var2 : this.entries) {
            if (var2 != null && !var2.completed && !var2.skipped) {
               return true;
            }
         }

         return false;
      }

      SafehouseFoodSystem.CookEntry nextSourceEntry() {
         for (SafehouseFoodSystem.CookEntry var2 : this.entries) {
            if (var2 != null
               && !var2.completed
               && !var2.skipped
               && !var2.loadedStation
               && var2.food != null
               && var2.food.getContainer() == var2.sourceContainer) {
               return var2;
            }
         }

         return null;
      }

      SafehouseFoodSystem.CookEntry nextInventoryEntry(IsoNPC var1, boolean var2) {
         ItemContainer var3 = var1 != null ? var1.getInventory() : null;

         for (SafehouseFoodSystem.CookEntry var5 : this.entries) {
            if (var5 != null
               && !var5.completed
               && var5.food != null
               && var5.food.getContainer() == var3
               && (var2 || !var5.skipped)
               && (!var2 || var5.loadedStation || var5.skipped)) {
               return var5;
            }
         }

         return null;
      }

      SafehouseFoodSystem.CookEntry nextReadyStationEntry(ItemContainer var1) {
         for (SafehouseFoodSystem.CookEntry var3 : this.entries) {
            if (var3 != null
               && !var3.completed
               && !var3.skipped
               && var3.food != null
               && var3.food.getContainer() == var1
               && (this.cleanupOnly || var3.isReady())) {
               return var3;
            }
         }

         return null;
      }

      boolean hasStationEntries(ItemContainer var1) {
         for (SafehouseFoodSystem.CookEntry var3 : this.entries) {
            if (var3 != null && !var3.completed && !var3.skipped && var3.food != null && var3.food.getContainer() == var1) {
               return true;
            }
         }

         return false;
      }

      boolean allStationEntriesReady(ItemContainer var1) {
         boolean var2 = false;

         for (SafehouseFoodSystem.CookEntry var4 : this.entries) {
            if (var4 != null && !var4.completed && !var4.skipped && var4.food != null && var4.food.getContainer() == var1) {
               var2 = true;
               if (!var4.isReady()) {
                  return false;
               }
            }
         }

         return var2;
      }

      int inventoryLoadedCount(IsoNPC var1) {
         ItemContainer var2 = var1 != null ? var1.getInventory() : null;
         int var3 = 0;

         for (SafehouseFoodSystem.CookEntry var5 : this.entries) {
            if (var5 != null && !var5.skipped && var5.food != null && var5.food.getContainer() == var2) {
               var3++;
            }
         }

         return var3;
      }

      int stationLoadedCount(ItemContainer var1) {
         int var2 = 0;

         for (SafehouseFoodSystem.CookEntry var4 : this.entries) {
            if (var4 != null && !var4.skipped && var4.food != null && var4.food.getContainer() == var1) {
               var2++;
            }
         }

         return var2;
      }

      int readyStationCount(ItemContainer var1) {
         int var2 = 0;

         for (SafehouseFoodSystem.CookEntry var4 : this.entries) {
            if (var4 != null && !var4.skipped && var4.food != null && var4.food.getContainer() == var1 && var4.isReady()) {
               var2++;
            }
         }

         return var2;
      }

      int readyOrCompletedCount() {
         int var1 = 0;

         for (SafehouseFoodSystem.CookEntry var3 : this.entries) {
            if (var3 != null && !var3.skipped && (var3.completed || var3.isReady())) {
               var1++;
            }
         }

         return var1;
      }

      int completedCount() {
         int var1 = 0;

         for (SafehouseFoodSystem.CookEntry var3 : this.entries) {
            if (var3 != null && var3.completed) {
               var1++;
            }
         }

         return var1;
      }

      String debugKey() {
         return "batch:" + this.entries.size();
      }
   }

   static final class CookQueueEntryView {
      final String recipeId;
      final int quantity;
      final String blockedReason;

      CookQueueEntryView(String var1, int var2, String var3) {
         this.recipeId = var1;
         this.quantity = var2;
         this.blockedReason = var3 != null ? var3 : "";
      }
   }

   static final class CookQueueView {
      boolean active;
      String activeRequestId = "";
      String activeState = NPCTranslation.text("IGUI_NPCFW_Common_Idle", "Idle");
      int queuedUnits;
      final int capacity = 24;
      final ArrayList<SafehouseFoodSystem.CookQueueEntryView> entries = new ArrayList<>();
   }

   private static final class CookRequest {
      final String recipeId;
      final String orderId;
      final String requesterNpcId;
      final IsoPlayer directRecipient;
      int quantity;
      long lastAttemptMs;
      int attempts;
      String blockedReason = "";

      CookRequest(String var1, int var2, long var3, String var5, String var6) {
         this(var1, var2, var3, var5, var6, null);
      }

      CookRequest(String var1, int var2, long var3, String var5, String var6, IsoPlayer var7) {
         this.recipeId = var1;
         this.orderId = SafehouseFoodSystem.safeText(var5, "");
         this.requesterNpcId = SafehouseFoodSystem.safeText(var6, "");
         this.directRecipient = var7;
         this.quantity = var2;
         this.lastAttemptMs = var3 - 2500L;
      }

      boolean isNpcMealRequest() {
         return !this.orderId.isEmpty() && !this.requesterNpcId.isEmpty();
      }

      boolean requiresDelivery() {
         return this.isNpcMealRequest() || this.directRecipient != null;
      }
   }

   static final class CookRequestAvailability {
      final boolean available;
      final String reason;

      private CookRequestAvailability(boolean var1, String var2) {
         this.available = var1;
         this.reason = var2;
      }

      static SafehouseFoodSystem.CookRequestAvailability available() {
         return new SafehouseFoodSystem.CookRequestAvailability(true, "");
      }

      static SafehouseFoodSystem.CookRequestAvailability unavailable(String var0) {
         return new SafehouseFoodSystem.CookRequestAvailability(
            false, var0 != null && !var0.trim().isEmpty() ? var0.trim() : NPCTranslation.text("IGUI_NPCFW_Cooking_NoValidPlan", "No valid cook plan.")
         );
      }
   }

   private static enum CookStep {
      NONE,
      MOVE_SOURCE,
      TAKE_SOURCE,
      MOVE_STATION,
      STORE_STATION,
      TAKE_STATION,
      MOVE_RETURN,
      STORE_READY;
   }

   private static final class CookingReturnEntry {
      final InventoryItem item;
      final FactionBase.StorageAssignment origin;
      final ItemContainer originalContainer;
      final boolean preferTools;
      final IdentityHashMap<FactionBase.StorageAssignment, Long> blockedStorages = new IdentityHashMap<>();
      boolean blockedLogged;
      long nextAttemptMs;
      NPCTask pendingTask;
      FactionBase.StorageAssignment pendingStorage;
      boolean pendingStore;

      CookingReturnEntry(InventoryItem var1, FactionBase.StorageAssignment var2, ItemContainer var3, boolean var4) {
         this.item = var1;
         this.origin = var2;
         this.originalContainer = var3;
         this.preferTools = var4;
      }

      void trackTask(NPCTask var1, FactionBase.StorageAssignment var2, boolean var3) {
         this.pendingTask = var1;
         this.pendingStorage = var2;
         this.pendingStore = var3;
      }

      void clearPendingTask() {
         this.pendingTask = null;
         this.pendingStorage = null;
         this.pendingStore = false;
      }

      void blockStorage(FactionBase.StorageAssignment var1, long var2) {
         if (var1 != null) {
            this.blockedStorages.put(var1, var2 + 10000L);
         }
      }

      boolean storageBlocked(FactionBase.StorageAssignment var1, long var2) {
         Long var4 = var1 != null ? this.blockedStorages.get(var1) : null;
         if (var4 == null) {
            return false;
         } else if (var4 <= var2) {
            this.blockedStorages.remove(var1);
            return false;
         } else {
            return true;
         }
      }

      long nextDestinationRetryMs(long var1) {
         long var3 = 0L;
         Iterator var5 = this.blockedStorages.entrySet().iterator();

         while (var5.hasNext()) {
            Long var6 = (Long)((Entry)var5.next()).getValue();
            if (var6 == null || var6 <= var1) {
               var5.remove();
            } else if (var3 == 0L || var6 < var3) {
               var3 = var6;
            }
         }

         return var3;
      }
   }

   private static final class CookingReturnSession {
      final IdentityHashMap<InventoryItem, SafehouseFoodSystem.CookingReturnEntry> items = new IdentityHashMap<>();
      boolean returning;

      void clearPendingTasks() {
         for (SafehouseFoodSystem.CookingReturnEntry var2 : this.items.values()) {
            if (var2 != null) {
               var2.clearPendingTask();
            }
         }
      }
   }

   private static enum DeliveryPhase {
      FETCH_MEAL,
      APPROACH_REQUESTER,
      GIVE_MEAL,
      RETURN_MEAL;
   }

   private static final class DirectDeliveryResult {
      final String recipeId;
      final int ordered;
      int delivered;
      int failed;

      DirectDeliveryResult(String var1, int var2) {
         this(var1, var2, 0, 0);
      }

      DirectDeliveryResult(String var1, int var2, int var3, int var4) {
         this.recipeId = SafehouseFoodSystem.safeText(var1, "");
         this.ordered = var2;
         this.delivered = var3;
         this.failed = var4;
      }
   }

   private static final class FoodCandidate {
      final FactionBase.StorageAssignment storage;
      final ItemContainer sourceContainer;
      final Food food;
      final NPCMoveTargets.Point point;
      final String reservationKey;

      FoodCandidate(FactionBase.StorageAssignment var1, ItemContainer var2, Food var3, NPCMoveTargets.Point var4, String var5) {
         this.storage = var1;
         this.sourceContainer = var2;
         this.food = var3;
         this.point = var4;
         this.reservationKey = var5;
      }
   }

   private static enum FoodCategory {
      READY_MEAL,
      COLD_COOKED,
      FROZEN_COOKED,
      RAW_DANGEROUS,
      RAW_INGREDIENT,
      SAFE_RAW_INGREDIENT,
      PANTRY_INGREDIENT,
      PERISHABLE,
      EMERGENCY_NONPERISHABLE,
      BAD_OR_BURNT;
   }

   private static final class FoodPlan {
      final FactionBase.StorageAssignment storage;
      final ItemContainer sourceContainer;
      final Food food;
      NPCMoveTargets.Point sourcePoint;
      final String reservationKey;
      SafehouseFoodSystem.Step pendingStep = SafehouseFoodSystem.Step.NONE;
      int stepAttempts;

      FoodPlan(FactionBase.StorageAssignment var1, ItemContainer var2, Food var3, NPCMoveTargets.Point var4, String var5) {
         this.storage = var1;
         this.sourceContainer = var2;
         this.food = var3;
         this.sourcePoint = var4;
         this.reservationKey = var5;
      }

      void markStep(SafehouseFoodSystem.Step var1) {
         if (this.pendingStep == var1) {
            this.stepAttempts++;
         } else {
            this.pendingStep = var1;
            this.stepAttempts = 1;
         }
      }

      void clearStep(SafehouseFoodSystem.Step var1) {
         if (this.pendingStep == var1) {
            this.pendingStep = SafehouseFoodSystem.Step.NONE;
            this.stepAttempts = 0;
         }
      }

      boolean stepFailed(SafehouseFoodSystem.Step var1, int var2, IsoNPC var3) {
         return this.pendingStep == var1 && this.stepAttempts >= var2 && !SafehouseFoodSystem.hasRunnableTask(var3);
      }

      boolean isValid(IsoNPC var1) {
         if (this.storage != null && this.food != null && this.sourcePoint != null) {
            if (var1 != null && this.food.getContainer() == var1.getInventory()) {
               return true;
            } else {
               ItemContainer var2 = SafehouseStorageAccess.resolveStorage(this.storage);
               return var2 != null
                  && this.sourceContainer != null
                  && this.food.getContainer() == this.sourceContainer
                  && SafehouseFoodSystem.containsContainerTree(var2, this.sourceContainer, 0);
            }
         } else {
            return false;
         }
      }

      String debugKey() {
         return this.reservationKey != null ? this.reservationKey : SafehouseFoodSystem.itemIdentityKey(this.food);
      }
   }

   private static final class KitchenProbe {
      long lastKitchenProbeMs;
      int lastKitchenSignature;
      boolean kitchenSignatureInitialized;
   }

   private static final class MealDeliveryPlan {
      final String orderId;
      final String requesterNpcId;
      final String recipeId;
      final Food food;
      final IsoPlayer directRecipient;
      FactionBase.StorageAssignment sourceStorage;
      NPCMoveTargets.Point sourcePoint;
      String reservationKey;
      SafehouseFoodSystem.DeliveryPhase phase = SafehouseFoodSystem.DeliveryPhase.FETCH_MEAL;
      NPCTask pendingTask;
      NPCMoveTargets.Point requesterTarget;
      int attempts;

      MealDeliveryPlan(
         String var1, String var2, String var3, Food var4, FactionBase.StorageAssignment var5, NPCMoveTargets.Point var6, String var7, IsoPlayer var8
      ) {
         this.orderId = SafehouseFoodSystem.safeText(var1, "");
         this.requesterNpcId = SafehouseFoodSystem.safeText(var2, "");
         this.recipeId = SafehouseFoodSystem.safeText(var3, "");
         this.food = var4;
         this.directRecipient = var8;
         this.sourceStorage = var5;
         this.sourcePoint = var6;
         this.reservationKey = SafehouseFoodSystem.safeText(var7, "");
      }

      boolean isDirectDelivery() {
         return this.directRecipient != null;
      }
   }

   private static final class MealRequest {
      final String requestId;
      final String npcId;
      SafehouseFoodSystem.MealRequestState state = SafehouseFoodSystem.MealRequestState.SEARCHING_STORAGE;
      String cookNpcId = "";
      String recipeId = "";
      float hunger;
      boolean emergency;
      int contactAttempts;
      int deferredAttempts;
      int deferredHungerTier;
      long lastSeenMs;
      long nextAttemptMs;
      long revisionRetryAfterMs;
      long observedAvailabilityRevision;
      String blockedReason = "";

      MealRequest(String var1, String var2) {
         this.requestId = var1;
         this.npcId = var2;
      }
   }

   private static enum MealRequestState {
      SEARCHING_STORAGE,
      APPROACHING_COOK,
      DEFERRED,
      QUEUED,
      COOKING,
      DELIVERY,
      HANDOFF,
      DELIVERED,
      CANCELED;
   }

   private static final class MealSearchPlan {
      final ArrayList<FactionBase.StorageAssignment> storages;
      int index;
      int moveAttempts;
      NPCMoveTargets.Point targetPoint;

      MealSearchPlan(ArrayList<FactionBase.StorageAssignment> var1) {
         this.storages = var1;
      }

      FactionBase.StorageAssignment currentStorage() {
         return this.index >= 0 && this.index < this.storages.size() ? this.storages.get(this.index) : null;
      }

      void nextStorage() {
         this.index++;
         this.moveAttempts = 0;
         this.targetPoint = null;
      }
   }

   private static final class Reservation {
      final String ownerKey;
      final long expiresAtMs;

      Reservation(String var1, long var2) {
         this.ownerKey = var1;
         this.expiresAtMs = var2;
      }
   }

   private static final class StationCandidate {
      final FactionBase.StorageAssignment storage;
      final NPCMoveTargets.Point point;

      StationCandidate(FactionBase.StorageAssignment var1, NPCMoveTargets.Point var2) {
         this.storage = var1;
         this.point = var2;
      }
   }

   private static enum Step {
      NONE,
      MOVE_SOURCE,
      TAKE;
   }
}
