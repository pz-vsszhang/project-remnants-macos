package npcfw.utils;

import java.util.ArrayList;
import java.util.Random;
import se.krka.kahlua.integration.LuaReturn;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;
import zombie.characters.IsoPlayer;
import zombie.debug.DebugLog;
import zombie.inventory.InventoryItem;
import zombie.inventory.InventoryItemFactory;
import zombie.inventory.types.HandWeapon;
import zombie.scripting.objects.AmmoType;

public class NPCOutfitter {
   private static final Random random = new Random();

   public static void outfit(IsoPlayer var0, NPCOutfitter.Profile var1) {
      if (var0 != null && var1 != null) {
         var0.getInventory().clear();
         var0.getWornItems().clear();
         var0.setPrimaryHandItem(null);
         var0.setSecondaryHandItem(null);
         switch (var1) {
            case CIVILIAN:
               equipRandomCivilianClothes(var0);
               equipMeleeWeapon(var0, false);
               break;
            case SURVIVOR:
               equipRandomCivilianClothes(var0);
               equipArmor(var0, "Base.Vest_BulletCivilian");
               equipMeleeWeapon(var0, true);
               if (random.nextBoolean()) {
                  equipFirearm(var0, "Base.Pistol");
               }
               break;
            case POLICE:
               equipPoliceUniform(var0);
               equipArmor(var0, "Base.Vest_BulletPolice");
               if (random.nextBoolean()) {
                  equipFirearm(var0, "Base.Shotgun");
               } else {
                  equipFirearm(var0, "Base.Pistol");
               }

               equipMeleeWeapon(var0, false);
               break;
            case MILITARY:
               equipMilitaryUniform(var0);
               equipArmor(var0, "Base.Vest_BulletArmy");
               equipFirearm(var0, "Base.AssaultRifle");
               equipItem(var0, "Base.HuntingKnife");
               break;
            case ARMORED:
               equipMilitaryUniform(var0);
               equipArmor(var0, "Base.Vest_BulletArmy");
               equipArmor(var0, "Base.Forearm_BulletproofVestArmor");
               equipArmor(var0, "Base.Shin_BulletproofVestArmor");
               equipArmor(var0, "Base.Thigh_BulletproofVestArmor");
               equipFirearm(var0, "Base.Shotgun");
               equipMeleeWeapon(var0, true);
               break;
            case BANDIT:
               equipRandomCivilianClothes(var0);
               wearClothing(var0, "Base.Hat_BalaclavaFull");
               equipArmor(var0, "Base.Vest_BulletCivilian");
               equipFirearm(var0, "Base.Pistol");
               equipMeleeWeapon(var0, true);
               break;
            case GUN_EXPERT:
               equipMilitaryUniform(var0);
               equipArmor(var0, "Base.Vest_BulletArmy");
               if (random.nextBoolean()) {
                  equipFirearm(var0, "Base.AssaultRifle");
               } else {
                  equipFirearm(var0, "Base.Shotgun");
               }
               break;
            case MELEE_EXPERT:
               equipRandomCivilianClothes(var0);
               wearClothing(var0, "Base.Jacket_Black");
               equipArmor(var0, "Base.Vest_BulletArmy");
               equipSpecificMelee(var0);
               break;
            case GUN_AND_MELEE:
               equipMilitaryUniform(var0);
               equipArmor(var0, "Base.Vest_BulletArmy");
               equipFirearm(var0, "Base.AssaultRifle");
               equipSpecificMelee(var0);
               break;
            case HEAVY_ARMOR:
               equipMilitaryUniform(var0);
               equipArmor(var0, "Base.Vest_BulletArmy");
               equipArmor(var0, "Base.Vambrace_BodyArmour_Left_Army");
               equipArmor(var0, "Base.Vambrace_BodyArmour_Right_Army");
               equipArmor(var0, "Base.GreaveBodyArmour_Left_Army");
               equipArmor(var0, "Base.GreaveBodyArmour_Right_Army");
               equipArmor(var0, "Base.ThighBodyArmour_L_Army");
               equipArmor(var0, "Base.ThighBodyArmour_R_Army");
               equipSpecificMelee(var0);
            case CUSTOM:
         }

         var0.resetModelNextFrame();
      }
   }

   public static void outfitFromString(IsoPlayer var0, String var1) {
      try {
         NPCOutfitter.Profile var2 = NPCOutfitter.Profile.valueOf(var1.toUpperCase());
         outfit(var0, var2);
      } catch (IllegalArgumentException var3) {
         DebugLog.log("[NPCFW] Invalid outfit profile: " + var1);
         outfit(var0, NPCOutfitter.Profile.SURVIVOR);
      }
   }

   private static void equipArmor(IsoPlayer var0, String var1) {
      InventoryItem var2 = InventoryItemFactory.CreateItem(var1);
      if (var2 != null) {
         var0.getInventory().AddItem(var2);

         try {
            var0.setWornItem(var2.getBodyLocation(), var2);
         } catch (Exception var4) {
            DebugLog.log("[NPCFW] Failed to wear armor: " + var4.getMessage());
         }
      }
   }

   public static HandWeapon equipFirearm(IsoPlayer var0, String var1) {
      InventoryItem var2 = InventoryItemFactory.CreateItem(resolveFirearmType(var1));
      if (var2 instanceof HandWeapon && ((HandWeapon)var2).isRanged()) {
         HandWeapon var3 = (HandWeapon)var2;
         var0.getInventory().AddItem(var2);
         var0.setPrimaryHandItem(var2);
         var0.setSecondaryHandItem(var3.isTwoHandWeapon() ? var2 : null);
         provisionAmmo(var0, var3);
         return var3;
      } else {
         return null;
      }
   }

   private static String resolveFirearmType(String var0) {
      if (LuaManager.env != null && LuaManager.thread != null && LuaManager.caller != null) {
         Object var1 = LuaManager.env.rawget("MarzGuns_OnCreate");
         if (!(var1 instanceof KahluaTable)) {
            return var0;
         } else {
            Object var2 = ((KahluaTable)var1).rawget("ComputeVanillaReplacementType");
            if (var2 == null) {
               return var0;
            } else {
               try {
                  LuaReturn var3 = LuaManager.caller.protectedCall(LuaManager.thread, var2, var0);
                  if (!var3.isSuccess()) {
                     DebugLog.log("[NPCFW] Firearm replacement failed for " + var0 + ": " + var3.getErrorString());
                  } else if (var3.size() > 0 && var3.get(0) instanceof String && !((String)var3.get(0)).isEmpty()) {
                     return (String)var3.get(0);
                  }
               } catch (Exception var4) {
                  DebugLog.log("[NPCFW] Firearm replacement failed for " + var0 + ": " + var4.getMessage());
               }

               return var0;
            }
         }
      } else {
         return var0;
      }
   }

   private static void provisionAmmo(IsoPlayer var0, HandWeapon var1) {
      if (var1.usesExternalMagazine()) {
         int var2 = 0;

         for (int var3 = 0; var3 < 3; var3++) {
            InventoryItem var4 = InventoryItemFactory.CreateItem(var1.getMagazineType());
            if (var4 != null) {
               var2 = Math.max(0, var4.getMaxAmmo());
               var4.setCurrentAmmoCount(var2);
               syncAmmoList(var4, var2);
               var0.getInventory().AddItem(var4);
            }
         }

         var1.setCurrentAmmoCount(var2);
         var1.setContainsClip(var2 > 0);
         var1.setRoundChambered(var2 > 0 && var1.haveChamber());
         if (var2 > 0) {
            var1.setMaxAmmo(var2);
         }
      } else {
         AmmoType var7 = var1.getAmmoType();
         if (var7 == null) {
            return;
         }

         String var8 = var7.getItemKey();
         int var9 = var1.getMaxAmmo();
         var1.setCurrentAmmoCount(var9);
         if (var1.haveChamber()) {
            var1.setRoundChambered(true);
         }

         for (int var5 = 0; var5 < var9 * 3; var5++) {
            InventoryItem var6 = InventoryItemFactory.CreateItem(var8);
            if (var6 != null) {
               var0.getInventory().AddItem(var6);
            }
         }
      }

      syncAmmoList(var1, var1.getCurrentAmmoCount() + (var1.isRoundChambered() ? 1 : 0));
   }

   private static void syncAmmoList(InventoryItem var0, int var1) {
      Object var2 = var0.getModData().rawget("AmmoList");
      if (var2 instanceof KahluaTable && var0.getAmmoType() != null) {
         KahluaTable var3 = (KahluaTable)var2;
         var3.wipe();

         for (int var4 = 1; var4 <= var1; var4++) {
            var3.rawset(var4, var0.getAmmoType().getItemKey());
         }
      }
   }

   private static void equipMeleeWeapon(IsoPlayer var0, boolean var1) {
      ArrayList var2 = new ArrayList();
      if (var1) {
         var2.add("Base.Axe");
         var2.add("Base.BaseballBat");
         var2.add("Base.Machete");
         var2.add("Base.Crowbar");
      } else {
         var2.add("Base.Hammer");
         var2.add("Base.KitchenKnife");
         var2.add("Base.Wrench");
         var2.add("Base.MetalPipe");
      }

      String var3 = (String)var2.get(random.nextInt(var2.size()));
      InventoryItem var4 = InventoryItemFactory.CreateItem(var3);
      if (var4 instanceof HandWeapon) {
         var0.getInventory().AddItem(var4);
         if (var0.getPrimaryHandItem() == null) {
            var0.setPrimaryHandItem(var4);
            if (((HandWeapon)var4).isTwoHandWeapon()) {
               var0.setSecondaryHandItem(var4);
            }
         }
      }
   }

   private static void equipSpecificMelee(IsoPlayer var0) {
      String[] var1 = new String[]{"Base.Machete", "Base.SpearShort", "Base.BaseballBat"};
      String var2 = var1[random.nextInt(var1.length)];
      InventoryItem var3 = InventoryItemFactory.CreateItem(var2);
      if (var3 instanceof HandWeapon) {
         var0.getInventory().AddItem(var3);
         if (var0.getPrimaryHandItem() == null) {
            var0.setPrimaryHandItem(var3);
            if (((HandWeapon)var3).isTwoHandWeapon()) {
               var0.setSecondaryHandItem(var3);
            }
         }
      }
   }

   private static void equipItem(IsoPlayer var0, String var1) {
      InventoryItem var2 = InventoryItemFactory.CreateItem(var1);
      if (var2 != null) {
         var0.getInventory().AddItem(var2);
      }
   }

   private static void wearClothing(IsoPlayer var0, String var1) {
      InventoryItem var2 = InventoryItemFactory.CreateItem(var1);
      if (var2 != null) {
         var0.getInventory().AddItem(var2);

         try {
            var0.setWornItem(var2.getBodyLocation(), var2);
         } catch (Exception var4) {
            DebugLog.log("[NPCFW] Failed to wear: " + var1);
         }
      }
   }

   private static void equipRandomCivilianClothes(IsoPlayer var0) {
      String[] var1 = new String[]{"Base.Tshirt_DefaultTEXTURE_TINT", "Base.Shirt_Lumberjack", "Base.Tshirt_PoloTINT"};
      String[] var2 = new String[]{"Base.TrousersMesh_DenimLight", "Base.Trousers_Denim", "Base.Shorts_ShortDenim"};
      String[] var3 = new String[]{"Base.Shoes_Sneakers", "Base.Shoes_Black", "Base.Shoes_TrainerTINT"};
      wearClothing(var0, var1[random.nextInt(var1.length)]);
      wearClothing(var0, var2[random.nextInt(var2.length)]);
      wearClothing(var0, var3[random.nextInt(var3.length)]);
   }

   private static void equipPoliceUniform(IsoPlayer var0) {
      wearClothing(var0, "Base.Shirt_PoliceBlue");
      wearClothing(var0, "Base.Trousers_Police");
      wearClothing(var0, "Base.Shoes_BlackBoots");
      wearClothing(var0, "Base.Hat_Police");
   }

   private static void equipMilitaryUniform(IsoPlayer var0) {
      wearClothing(var0, "Base.Shirt_CamoGreen");
      wearClothing(var0, "Base.Trousers_CamoGreen");
      wearClothing(var0, "Base.Shoes_ArmyBoots");
      wearClothing(var0, "Base.Hat_Army");
   }

   public static enum Profile {
      CIVILIAN,
      SURVIVOR,
      POLICE,
      MILITARY,
      ARMORED,
      BANDIT,
      GUN_EXPERT,
      MELEE_EXPERT,
      GUN_AND_MELEE,
      HEAVY_ARMOR,
      CUSTOM;
   }
}
