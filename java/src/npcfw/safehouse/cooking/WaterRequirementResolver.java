package npcfw.safehouse.cooking;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import npcfw.core.NPCTranslation;
import zombie.characters.IsoGameCharacter;
import zombie.entity.components.fluids.Fluid;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.scripting.entity.components.crafting.CraftRecipe;
import zombie.scripting.entity.components.crafting.InputScript;

public final class WaterRequirementResolver {
   private static final float EPSILON = 0.001F;

   public WaterRequirementResolver.Resolution resolve(float var1, List<WaterRequirementResolver.CarrierDescriptor> var2, boolean var3) {
      return this.resolve(var1, var2, var3 ? Float.MAX_VALUE : 0.0F);
   }

   public WaterRequirementResolver.Resolution resolve(float var1, List<WaterRequirementResolver.CarrierDescriptor> var2, float var3) {
      float var4 = Math.max(0.01F, var1);
      float var5 = Math.max(0.0F, var3);
      boolean var6 = var5 > 0.001F;
      ArrayList<WaterRequirementResolver.CarrierDescriptor> var7 = new ArrayList();
      float var8 = 0.0F;
      float var9 = 0.0F;
      if (var2 != null) {
         for (WaterRequirementResolver.CarrierDescriptor var11 : var2) {
            if (var11 != null && (!var11.conflictingInput || var11.explicitCarrier)) {
               var8 += var11.storedWater + (var11.fillable ? var11.freeCapacity : 0.0F);
               if (var11.fillable) {
                  var9 += var11.freeCapacity;
               }

               if (var11.storedWater > 0.001F || var6 && var11.fillable && var11.freeCapacity > 0.001F) {
                  var7.add(var11);
               }
            }
         }
      }

      float var22 = 0.0F;

      for (WaterRequirementResolver.CarrierDescriptor var12 : var7) {
         var22 += var12.storedWater;
      }

      boolean var24 = var22 + 0.001F < var4;
      if (var24 && !var6) {
         return WaterRequirementResolver.Resolution.unavailable(
            var4, var22, true, var8, NPCTranslation.text("IGUI_NPCFW_Cooking_StoredWaterInsufficient", "Stored water is insufficient.")
         );
      } else if (var24 && var22 + Math.min(var9, var5) + 0.001F < var4) {
         return WaterRequirementResolver.Resolution.unavailable(
            var4,
            var22 + Math.min(var9, var5),
            true,
            var8,
            NPCTranslation.text("IGUI_NPCFW_Cooking_AssignedWaterInsufficient", "Assigned water source does not contain enough water.")
         );
      } else {
         ArrayList<WaterRequirementResolver.CarrierDescriptor> var25 = new ArrayList();

         for (WaterRequirementResolver.CarrierDescriptor var14 : var7) {
            float var15 = var14.storedWater + (var24 && var14.fillable ? Math.min(var14.freeCapacity, var5) : 0.0F);
            if (var15 > 0.001F) {
               var25.add(var14);
            }
         }

         var25.sort(Comparator.comparingDouble(var2x -> score(var2x, var4, var24)));
         WaterRequirementResolver.CarrierDescriptor var26 = null;

         for (WaterRequirementResolver.CarrierDescriptor var29 : var25) {
            float var16 = var29.storedWater + (var24 && var29.fillable ? Math.min(var29.freeCapacity, var5) : 0.0F);
            if (!(var16 + 0.001F < var4) && (var26 == null || score(var29, var4, var24) < score(var26, var4, var24))) {
               var26 = var29;
            }
         }

         ArrayList<WaterRequirementResolver.CarrierUse> var28 = new ArrayList();
         if (var26 != null) {
            addUse(var28, var26, var4, var24);
         } else {
            float var30 = var4;
            float var32 = var5;

            for (WaterRequirementResolver.CarrierDescriptor var18 : var25) {
               if (var30 <= 0.001F) {
                  break;
               }

               float var19 = var18.storedWater + (var24 && var18.fillable ? Math.min(var18.freeCapacity, var32) : 0.0F);
               if (!(var19 <= 0.001F)) {
                  float var20 = Math.min(var30, var19);
                  addUse(var28, var18, var20, var24);
                  WaterRequirementResolver.CarrierUse var21 = (WaterRequirementResolver.CarrierUse)var28.get(var28.size() - 1);
                  var32 = Math.max(0.0F, var32 - var21.fillAmount);
                  var30 -= var20;
               }
            }

            if (var30 > 0.001F) {
               float var35 = 0.0F;

               for (WaterRequirementResolver.CarrierDescriptor var38 : var25) {
                  var35 += var38.storedWater + (var24 && var38.fillable ? var38.freeCapacity : 0.0F);
               }

               return WaterRequirementResolver.Resolution.unavailable(
                  var4,
                  Math.min(var35, var4 - var30),
                  var24,
                  var8,
                  var25.isEmpty()
                     ? NPCTranslation.text("IGUI_NPCFW_Cooking_NoWaterContainer", "No suitable water container.")
                     : NPCTranslation.text("IGUI_NPCFW_Cooking_WaterContainerCapacityInsufficient", "Water-container capacity is insufficient.")
               );
            }
         }

         float var31 = 0.0F;
         float var33 = 0.0F;

         for (WaterRequirementResolver.CarrierUse var36 : var28) {
            var31 += var36.amount;
            var33 += var36.fillAmount;
         }

         return new WaterRequirementResolver.Resolution(var4, var31, var33 > 0.001F, var8, Collections.unmodifiableList(var28), "");
      }
   }

   public WaterRequirementResolver.LiveRequirement resolve(
      CookingContextSnapshot var1, CraftRecipe var2, InputScript var3, InputScript var4, boolean var5, Map<InventoryItem, Float> var6
   ) {
      return this.resolve(var1, var2, var3, var4, var5, var6, null, 0.0F);
   }

   public WaterRequirementResolver.LiveRequirement resolve(
      CookingContextSnapshot var1, CraftRecipe var2, InputScript var3, InputScript var4, boolean var5, Map<InventoryItem, Float> var6, float var7
   ) {
      return this.resolve(var1, var2, var3, var4, var5, var6, null, var7);
   }

   public WaterRequirementResolver.LiveRequirement resolve(
      CookingContextSnapshot var1,
      CraftRecipe var2,
      InputScript var3,
      InputScript var4,
      boolean var5,
      Map<InventoryItem, Float> var6,
      Map<InventoryItem, Float> var7,
      float var8
   ) {
      float var9 = requiredAmount(var3);
      ArrayList var10 = new ArrayList();
      if (var1 != null) {
         for (CookingContextSnapshot.ItemRef var12 : var1.items) {
            InventoryItem var13 = var12 != null ? var12.item : null;
            if (var13 != null
               && !var12.reservedByOther
               && var13.getFluidContainer() != null
               && (var7 == null || RecipePlanner.identityAvailable(1.0F, var7.getOrDefault(var13, 0.0F)))
               && var12.container != null
               && (var12.container.isInventory() || var12.container.interactionPoint != null)
               && matchesCarrier(var4, var13)) {
               float var14 = var6 != null ? Math.max(0.0F, var6.getOrDefault(var13, 0.0F)) : 0.0F;
               float var15 = waterAmount(var3, var13);
               float var16 = Math.min(var15, var14);
               float var17 = Math.max(0.0F, var15 - var14);
               float var18 = waterFreeCapacity(var13) + var16;
               boolean var19 = var1.hasUsableWaterSource();
               boolean var20 = var18 > 0.001F && (!var19 || hasCompatibleSource(var1, var13));
               boolean var21 = matchesNonWaterInput(var2, var4, var13, var1.npc);
               String var22 = Integer.toString(System.identityHashCode(var13));
               WaterRequirementResolver.CarrierDescriptor var23 = new WaterRequirementResolver.CarrierDescriptor(
                  var22, itemDisplayName(var13), var17, var18, var20, var21, var5, preference(var13)
               );
               var10.add(var23);
            }
         }
      }

      float var24 = var1 != null ? Math.max(0.0F, var1.waterAvailableAmount - Math.max(0.0F, var8)) : 0.0F;
      WaterRequirementResolver.Resolution var25 = this.resolve(var9, var10, var24);
      ArrayList var26 = new ArrayList();
      ArrayList var27 = new ArrayList();

      for (WaterRequirementResolver.CarrierUse var29 : var25.carriers) {
         InventoryItem var30 = null;

         for (CookingContextSnapshot.ItemRef var33 : var1.items) {
            if (var33 != null && Integer.toString(System.identityHashCode(var33.item)).equals(var29.carrier.id)) {
               var30 = var33.item;
               break;
            }
         }

         if (var30 != null) {
            var26.add(var30);
            if (var6 != null) {
               float var32 = var6.getOrDefault(var30, 0.0F);
               var6.put(var30, var32 + var29.amount);
            }

            if (var29.fillAmount > 0.001F) {
               var27.add(new WaterRequirementResolver.FillTarget(var30, var29.fillAmount));
            }
         }
      }

      return new WaterRequirementResolver.LiveRequirement(var3, var4, var9, var25, var26, var27, var5);
   }

   public static float requiredAmount(InputScript var0) {
      if (var0 == null) {
         return 0.01F;
      } else {
         try {
            return Math.max(0.01F, var0.getAmount());
         } catch (Throwable var2) {
            return 0.01F;
         }
      }
   }

   public static float waterAmount(InputScript var0, InventoryItem var1) {
      if (var0 != null && var1 != null && var1.getFluidContainer() != null) {
         try {
            if (var0.isFluidMatch(var1.getFluidContainer())) {
               return Math.max(0.0F, var1.getFluidContainer().getAmount());
            }
         } catch (Throwable var3) {
         }

         return 0.0F;
      } else {
         return 0.0F;
      }
   }

   public static float waterFreeCapacity(InventoryItem var0) {
      if (var0 != null && var0.getFluidContainer() != null) {
         try {
            FluidContainer var1 = var0.getFluidContainer();
            if (var1.canAddFluid(Fluid.Water) || var1.canAddFluid(Fluid.TaintedWater) || var1.canAddFluid(Fluid.CarbonatedWater)) {
               return Math.max(0.0F, var1.getFreeCapacity());
            }
         } catch (Throwable var2) {
         }

         return 0.0F;
      } else {
         return 0.0F;
      }
   }

   private static void addUse(List<WaterRequirementResolver.CarrierUse> var0, WaterRequirementResolver.CarrierDescriptor var1, float var2, boolean var3) {
      float var4 = Math.min(var2, var1.storedWater);
      float var5 = var3 ? Math.max(0.0F, var2 - var4) : 0.0F;
      var0.add(new WaterRequirementResolver.CarrierUse(var1, var2, var4, var5));
   }

   private static float score(WaterRequirementResolver.CarrierDescriptor var0, float var1, boolean var2) {
      float var3 = var0.storedWater + (var2 && var0.fillable ? var0.freeCapacity : 0.0F);
      float var4 = var0.preference;
      if (var3 + 0.001F >= var1) {
         var4 -= 50.0F;
      }

      var4 -= Math.min(var1, var0.storedWater) * 5.0F;
      return var4 - Math.min(var1, var3) * 0.5F;
   }

   private static boolean hasCompatibleSource(CookingContextSnapshot var0, InventoryItem var1) {
      if (var0 != null && var1 != null && var1.getFluidContainer() != null) {
         for (CookingContextSnapshot.WaterSourceRef var3 : var0.waterSources) {
            if (var3 != null && var3.object != null && var3.point != null) {
               try {
                  if (var3.object.canTransferFluidTo(var1.getFluidContainer())) {
                     return true;
                  }
               } catch (Throwable var5) {
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static boolean matchesCarrier(InputScript var0, InventoryItem var1) {
      if (var1 == null || var1.getFluidContainer() == null) {
         return false;
      } else {
         return var0 != null && !RecipeIntrospection.isFluidCarrierPlaceholder(var0) ? RecipeIntrospection.itemMatchesInput(var0, var1, null) : true;
      }
   }

   private static boolean matchesNonWaterInput(CraftRecipe var0, InputScript var1, InventoryItem var2, IsoGameCharacter var3) {
      if (var0 != null && var0.getInputs() != null && var2 != null) {
         for (InputScript var5 : var0.getInputs()) {
            if (var5 != null
               && var5 != var1
               && !var5.isAutomationOnly()
               && !RecipeIntrospection.isFluidInput(var5)
               && RecipeIntrospection.waterConsumeInput(var5) == null
               && RecipeIntrospection.itemMatchesInput(var5, var2, var3)) {
               return true;
            }
         }

         return false;
      } else {
         return false;
      }
   }

   private static float preference(InventoryItem var0) {
      String var1 = (safe(var0 != null ? var0.getFullType() : "") + " " + safe(var0 != null ? var0.getType() : "") + " " + itemDisplayName(var0))
         .toLowerCase(Locale.ROOT)
         .replaceAll("[^a-z0-9]+", "");
      if (var1.contains("waterbottle") || var1.contains("popbottle") || var1.contains("canteen") || var1.contains("militaryflask") || var1.contains("flask")) {
         return 0.0F;
      } else if (var1.contains("bottle")) {
         return 2.0F;
      } else if (var1.contains("jug") || var1.contains("bucket") || var1.contains("kettle")) {
         return 6.0F;
      } else if (var1.contains("pot") || var1.contains("saucepan")) {
         return 12.0F;
      } else if (var1.contains("bowl")) {
         return 30.0F;
      } else {
         return !var1.contains("cup") && !var1.contains("mug") && !var1.contains("glass") ? 16.0F : 35.0F;
      }
   }

   private static String itemDisplayName(InventoryItem var0) {
      try {
         return var0 != null && var0.getDisplayName() != null
            ? var0.getDisplayName()
            : NPCTranslation.text("IGUI_NPCFW_Cooking_WaterContainer", "Water Container");
      } catch (Throwable var2) {
         return NPCTranslation.text("IGUI_NPCFW_Cooking_WaterContainer", "Water Container");
      }
   }

   private static String safe(String var0) {
      return var0 != null ? var0 : "";
   }

   public static final class CarrierDescriptor {
      public final String id;
      public final String label;
      public final float storedWater;
      public final float freeCapacity;
      public final boolean fillable;
      public final boolean conflictingInput;
      public final boolean explicitCarrier;
      public final float preference;

      public CarrierDescriptor(String var1, String var2, float var3, float var4, boolean var5, boolean var6, boolean var7, float var8) {
         this.id = var1 != null ? var1 : "";
         this.label = var2 != null ? var2 : NPCTranslation.text("IGUI_NPCFW_Cooking_WaterContainer", "Water Container");
         this.storedWater = Math.max(0.0F, var3);
         this.freeCapacity = Math.max(0.0F, var4);
         this.fillable = var5;
         this.conflictingInput = var6;
         this.explicitCarrier = var7;
         this.preference = var8;
      }
   }

   public static final class CarrierUse {
      public final WaterRequirementResolver.CarrierDescriptor carrier;
      public final float amount;
      public final float storedAmount;
      public final float fillAmount;

      CarrierUse(WaterRequirementResolver.CarrierDescriptor var1, float var2, float var3, float var4) {
         this.carrier = var1;
         this.amount = var2;
         this.storedAmount = var3;
         this.fillAmount = var4;
      }
   }

   public static final class FillTarget {
      public final InventoryItem item;
      public final float amount;

      FillTarget(InventoryItem var1, float var2) {
         this.item = var1;
         this.amount = Math.max(0.0F, var2);
      }
   }

   public static final class LiveRequirement {
      public final InputScript fluidInput;
      public final InputScript carrierInput;
      public final float requiredAmount;
      public final WaterRequirementResolver.Resolution resolution;
      public final List<InventoryItem> carriers;
      public final List<WaterRequirementResolver.FillTarget> fillTargets;
      public final boolean explicitCarrier;

      LiveRequirement(
         InputScript var1,
         InputScript var2,
         float var3,
         WaterRequirementResolver.Resolution var4,
         List<InventoryItem> var5,
         List<WaterRequirementResolver.FillTarget> var6,
         boolean var7
      ) {
         this.fluidInput = var1;
         this.carrierInput = var2;
         this.requiredAmount = var3;
         this.resolution = var4;
         this.carriers = Collections.unmodifiableList(new ArrayList<>(var5));
         this.fillTargets = Collections.unmodifiableList(new ArrayList<>(var6));
         this.explicitCarrier = var7;
      }
   }

   public static final class Resolution {
      public final float requiredAmount;
      public final float availableAmount;
      public final boolean sourceRequired;
      public final float containerCapacity;
      public final boolean containerAvailable;
      public final List<WaterRequirementResolver.CarrierUse> carriers;
      public final String blockedReason;

      Resolution(float var1, float var2, boolean var3, float var4, List<WaterRequirementResolver.CarrierUse> var5, String var6) {
         this.requiredAmount = var1;
         this.availableAmount = Math.max(0.0F, var2);
         this.sourceRequired = var3;
         this.containerCapacity = Math.max(0.0F, var4);
         this.containerAvailable = this.containerCapacity + 0.001F >= var1;
         this.carriers = var5 != null ? var5 : Collections.emptyList();
         this.blockedReason = var6 != null ? var6 : "";
      }

      static WaterRequirementResolver.Resolution unavailable(float var0, float var1, boolean var2, float var3, String var4) {
         return new WaterRequirementResolver.Resolution(var0, var1, var2, var3, Collections.emptyList(), var4);
      }

      public boolean isAvailable() {
         return this.blockedReason.isEmpty() && this.availableAmount + 0.001F >= this.requiredAmount;
      }

      public float sourceAmountUsed() {
         float var1 = 0.0F;

         for (WaterRequirementResolver.CarrierUse var3 : this.carriers) {
            if (var3 != null) {
               var1 += var3.fillAmount;
            }
         }

         return var1;
      }
   }
}
