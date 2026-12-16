package npcfw.safehouse;

import java.util.Locale;
import zombie.entity.components.fluids.FluidCategory;
import zombie.entity.components.fluids.FluidContainer;
import zombie.inventory.InventoryItem;
import zombie.inventory.types.Clothing;
import zombie.inventory.types.Food;
import zombie.inventory.types.HandWeapon;
import zombie.inventory.types.InventoryContainer;
import zombie.inventory.types.Key;
import zombie.inventory.types.Literature;
import zombie.inventory.types.Moveable;
import zombie.inventory.types.Radio;
import zombie.inventory.types.WeaponPart;
import zombie.scripting.objects.Item;
import zombie.scripting.objects.ItemTag;

public final class SafehouseSupplyRole {
   private SafehouseSupplyRole() {
   }

   public static String parentRole(String var0) {
      String var1 = SafehouseStorageAccess.normalizeRole(var0);
      switch (var1) {
         case "BOOKS_TRAINING":
         case "BOOKS_RECIPES":
            return "BOOKS";
         case "WEAPONS_PARTS":
            return "WEAPONS";
         case "CONTAINERS_EMPTY":
            return "GEAR_CONTAINERS";
         default:
            return null;
      }
   }

   public static String storageRoleFor(InventoryItem var0) {
      if (var0 == null) {
         return null;
      } else {
         String var1 = lower(var0.getType());
         Item var2 = var0.getScriptItem();
         if (!(var0 instanceof Clothing) && !SafehouseEquipmentRole.isWearableBag(var0) && (!(var0 instanceof HandWeapon) || !((HandWeapon)var0).isRanged())) {
            FluidContainer var3 = SafehouseFoodRole.fluidOf(var0);
            if ((var3 == null || var3.isEmpty()) && var0.hasTag(ItemTag.EMPTY_CAN)) {
               return "TRASH";
            } else if (var3 != null) {
               if (var3.isEmpty()) {
                  String var9 = SafehouseToolRole.storageRoleFor(var0);
                  return "TOOLS_COOKING".equals(var9) ? var9 : "CONTAINERS_EMPTY";
               } else if (var3.isCategory(FluidCategory.Fuel)) {
                  return "MATERIALS_FUEL";
               } else if (var3.isCategory(FluidCategory.Paint)) {
                  return "MATERIALS_PAINT";
               } else if (var3.isCategory(FluidCategory.Medical)) {
                  return "MEDICAL";
               } else {
                  String var8 = var3.getPrimaryFluid() != null ? lower(var3.getPrimaryFluid().getFluidTypeString()) : "";
                  if (var8.equals("bleach") || var8.equals("cleaningliquid")) {
                     return "HOUSEHOLD";
                  } else if (var3.isCategory(FluidCategory.Dyes) || var3.isCategory(FluidCategory.HairDyes)) {
                     return "HOUSEHOLD";
                  } else if (var3.isPoisonous() || var3.isTainted() || var3.isCategory(FluidCategory.Hazardous) || var3.isCategory(FluidCategory.Poisons)) {
                     return "LIQUIDS_UNSAFE";
                  } else {
                     return !SafehouseFoodRole.isEdibleDrink(var3) && !var3.isCategory(FluidCategory.Alcoholic) ? "GENERAL" : null;
                  }
               }
            } else {
               if (var0 instanceof Food) {
                  Food var4 = (Food)var0;
                  if (SafehouseFoodRole.isUnsafeFood(var4)) {
                     return var4.isRotten()
                           && !var4.isBurnt()
                           && !var4.isPoison()
                           && !var4.isTainted()
                           && var4.getPoisonPower() <= 0
                           && !var0.hasTag(ItemTag.CANT_COMPOST)
                        ? "FARMING_COMPOST"
                        : null;
                  }

                  String var5 = lower(var4.getFoodType());
                  if (var5.equals("animalfeed") || var5.equals("dogfood") || var5.equals("catfood")) {
                     return "FARMING_FEED";
                  }
               }

               if (var0.hasTag(ItemTag.IS_COMPOSTABLE)) {
                  return "FARMING_COMPOST";
               } else if (var0.hasTag(ItemTag.SMOKABLE) || var1.equals("smokingpipe") || var1.equals("canpipe")) {
                  return "TOBACCO";
               } else if (var0.hasTag(ItemTag.FISHING_ROD)
                  || var0.hasTag(ItemTag.FISHING_LINE)
                  || var0.hasTag(ItemTag.FISHING_HOOK)
                  || var0.hasTag(ItemTag.FISHING_NET)
                  || var0.hasTag(ItemTag.FISHING_SPEAR)
                  || var1.equals("worm")) {
                  return "OUTDOORS_FISHING";
               } else if (var0.isTrap()) {
                  return "OUTDOORS_TRAPPING";
               } else if (var0 instanceof WeaponPart) {
                  return "WEAPONS_PARTS";
               } else if (var0 instanceof Key || var0.hasTag(ItemTag.KEY_RING)) {
                  return "SECURITY";
               } else if (var0.IsMap()) {
                  return "DOCUMENTS";
               } else if (var0.hasTag(ItemTag.IS_MEMENTO)) {
                  return "KEEPSAKES";
               } else if (var0 instanceof Literature) {
                  Literature var7 = (Literature)var0;
                  String var10 = lower(var7.getSkillTrained());
                  if (!var10.isEmpty() && !var10.equals("none")) {
                     return "BOOKS_TRAINING";
                  } else {
                     return var7.getLearnedRecipes() != null && !var7.getLearnedRecipes().isEmpty() ? "BOOKS_RECIPES" : "BOOKS";
                  }
               } else if (var0.getMechanicType() > 0
                  || var0.hasTag(ItemTag.CAR_BATTERY)
                  || var0.hasTag(ItemTag.WHOLE_TIRE)
                  || var0.hasTag(ItemTag.BRAKE)
                  || var0.hasTag(ItemTag.LIGHTBAR)
                  || var1.equals("engineparts")
                  || var1.equals("carbatterycharger")) {
                  return "VEHICLE_PARTS";
               } else if (var0.canEmitLight()
                  || var0.hasTag(ItemTag.FLASHLIGHT)
                  || var0.hasTag(ItemTag.FLASHLIGHT_PILLAR)
                  || var1.equals("battery")
                  || var1.equals("batterybox")) {
                  return "LIGHTING";
               } else if (var0.isRecordedMedia()
                  || var1.startsWith("vhs_")
                  || var1.equals("cdplayer")
                  || var1.equals("videogame")
                  || var1.equals("dice")
                  || var1.equals("carddeck")) {
                  return "RECREATION";
               } else if (var0 instanceof Radio
                  || var0.hasTag(ItemTag.TVREMOTE)
                  || var1.equals("headphones")
                  || var1.equals("earbuds")
                  || var1.equals("pager")
                  || var1.equals("homealarm")) {
                  return "ELECTRONICS_DEVICES";
               } else if (var0.hasTag(ItemTag.LIGHTER)
                  || var0.hasTag(ItemTag.REFILLABLE_LIGHTER)
                  || var1.equals("matches")
                  || var1.startsWith("tent")
                  || var1.startsWith("sleepingbag")) {
                  return "OUTDOORS_CAMPING";
               } else if (var0.hasTag(ItemTag.CLEAN_STAINS)
                  || var0.hasTag(ItemTag.TOILET_BRUSH)
                  || var1.equals("soap2")
                  || var1.equals("toothpaste")
                  || var1.equals("toothbrush")
                  || var1.equals("bleach")
                  || var1.equals("bathtowel")) {
                  return "HOUSEHOLD";
               } else if (var1.equals("emptyjar") || var1.equals("jar") || var1.equals("jarbox")) {
                  return "CONTAINERS_EMPTY";
               } else if (var0 instanceof InventoryContainer) {
                  return "GEAR_CONTAINERS";
               } else if (var0 instanceof Moveable) {
                  return "FURNITURE";
               } else {
                  String var6 = lower(var0.getDisplayCategory());
                  if (var6.startsWith("fishing")) {
                     return "OUTDOORS_FISHING";
                  } else if (var6.startsWith("trapping")) {
                     return "OUTDOORS_TRAPPING";
                  } else if (var6.startsWith("camping") || var6.equals("firesource")) {
                     return "OUTDOORS_CAMPING";
                  } else if (var6.startsWith("household") || var6.startsWith("appearance")) {
                     return "HOUSEHOLD";
                  } else if (var6.startsWith("entertainment") || var6.startsWith("instrument") || var6.startsWith("sports")) {
                     return "RECREATION";
                  } else if (var6.startsWith("memento")) {
                     return "KEEPSAKES";
                  } else if (var6.startsWith("cartography")) {
                     return "DOCUMENTS";
                  } else if (var6.startsWith("security")) {
                     return "SECURITY";
                  } else if (var6.startsWith("lightsource")) {
                     return "LIGHTING";
                  } else if (var6.startsWith("communications")) {
                     return "ELECTRONICS_DEVICES";
                  } else if (var6.startsWith("skillbook")) {
                     return "BOOKS_TRAINING";
                  } else if (var6.startsWith("furniture")) {
                     return "FURNITURE";
                  } else if (!(var0 instanceof HandWeapon)
                     && !(var0 instanceof Food)
                     && var6.startsWith("vehiclemaintenance")
                     && SafehouseToolRole.storageRoleFor(var0) == null) {
                     return "VEHICLE_PARTS";
                  } else {
                     return var2 != null && !(var0 instanceof Food) && var2.isMedicalLoot() ? "MEDICAL" : null;
                  }
               }
            }
         } else {
            return null;
         }
      }
   }

   private static String lower(String var0) {
      return var0 != null ? var0.toLowerCase(Locale.ROOT) : "";
   }
}
