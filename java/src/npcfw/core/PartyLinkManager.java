package npcfw.core;

import npcfw.ai.bt.Blackboard;
import npcfw.ai.combat.CQBMode;
import npcfw.data.NPCData;
import npcfw.vehicle.NPCVehicleDriver;
import npcfw.vehicle.VehicleAccess;
import zombie.characters.IsoPlayer;
import zombie.characters.CharacterTimedActions.BaseAction;
import zombie.iso.IsoMovingObject;

public final class PartyLinkManager {
   public static final String PLAYER_GROUP_ID = "PLAYER";
   private static final String NPC_GROUP_PREFIX = "NPC:";
   private static long unlinkGroupCounter = 0L;

   private PartyLinkManager() {
   }

   public static String getGroupId(Object var0) {
      if (var0 instanceof IsoNPC) {
         IsoNPC var1 = (IsoNPC)var0;
         NPCData var2 = var1.getNPCData();
         if (var2 != null && NPCManager.isActivePartyMember(var2)) {
            var2.partyLinkGroupId = normalizeGroupId(var2.partyLinkGroupId);
            return var2.partyLinkGroupId;
         }
      }

      return "PLAYER";
   }

   public static boolean areLinked(Object var0, Object var1) {
      return isPartyLinkCharacter(var0) && isPartyLinkCharacter(var1) ? getGroupId(var0).equals(getGroupId(var1)) : false;
   }

   public static boolean isLinkedToLeader(Object var0, IsoMovingObject var1) {
      if (var0 == null || var1 == null) {
         return false;
      } else {
         return var0 == var1 ? true : areLinked(var0, var1);
      }
   }

   public static void linkToLeader(IsoNPC var0, IsoMovingObject var1) {
      setGroupId(var0, getGroupId(var1));
      PartyFormation.get(var1).setMember(var0);
      if (var1 instanceof IsoPlayer) {
         CQBMode.setEnabled(var0, CQBMode.isEnabled((IsoPlayer)var1));
      }
   }

   public static void unlink(IsoNPC var0) {
      setGroupId(var0, uniqueUnlinkGroupId(var0));
   }

   public static boolean linkMemberToTarget(Object var0, Object var1) {
      if (!isPartyLinkCharacter(var0) || !isPartyLinkCharacter(var1)) {
         return false;
      } else if (var0 == var1) {
         return true;
      } else if (var0 instanceof IsoNPC) {
         IsoNPC var2 = (IsoNPC)var0;
         linkToLeader(var2, (IsoMovingObject)var1);
         if (var1 instanceof IsoNPC) {
            var2.setOrderFollow((IsoMovingObject)var1);
         }

         return true;
      } else if (var0 instanceof IsoPlayer) {
         if (var1 instanceof IsoNPC) {
            CQBMode.setEnabled((IsoPlayer)var0, CQBMode.isEnabled((IsoPlayer)var1));
            moveGroup(getGroupId(var1), "PLAYER");
            PartyFormation.get(var1).setGroup((IsoPlayer)var0);
         }

         return true;
      } else {
         return false;
      }
   }

   public static boolean unlinkMemberFromGroup(Object var0) {
      if (!isPartyLinkCharacter(var0)) {
         return false;
      } else if (var0 instanceof IsoNPC) {
         unlink((IsoNPC)var0);
         return true;
      } else {
         return var0 instanceof IsoPlayer ? splitPlayerLinkedNPCs() : false;
      }
   }

   public static void linkGroupToLeader(IsoNPC var0, IsoMovingObject var1) {
      if (var0 != null && var1 != null) {
         String var2 = getGroupId(var0);
         String var3 = getGroupId(var1);

         try {
            for (IsoNPC var5 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var5 != null && !var5.isDead() && NPCManager.isActivePartyMember(var5) && var2.equals(getGroupId(var5))) {
                  setGroupId(var5, var3);
                  PartyFormation.get(var1).setMember(var5);
                  if (var1 instanceof IsoPlayer) {
                     CQBMode.setEnabled(var5, CQBMode.isEnabled((IsoPlayer)var1));
                  }
               }
            }
         } catch (Exception var6) {
            System.out.println("[NPCFW] PartyLinkManager link group error: " + var6.getMessage());
         }
      }
   }

   public static void unlinkGroupFromLeader(IsoNPC var0, IsoMovingObject var1) {
      if (var0 != null && var1 != null) {
         String var2 = getGroupId(var1);
         String var3 = uniqueGroupId(var0);

         try {
            for (IsoNPC var5 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var5 != null && var5 != var1 && !var5.isDead() && NPCManager.isActivePartyMember(var5) && var2.equals(getGroupId(var5))) {
                  setGroupId(var5, var3);
               }
            }
         } catch (Exception var6) {
            System.out.println("[NPCFW] PartyLinkManager unlink group error: " + var6.getMessage());
         }
      }
   }

   private static boolean splitPlayerLinkedNPCs() {
      String var0 = null;
      boolean var1 = false;

      try {
         for (IsoNPC var3 : NPCManager.getInstance().getPhasedInNPCs()) {
            if (var3 != null && !var3.isDead() && NPCManager.isActivePartyMember(var3) && "PLAYER".equals(getGroupId(var3))) {
               if (var0 == null) {
                  var0 = uniqueGroupId(var3);
               }

               setGroupId(var3, var0);
               var1 = true;
            }
         }
      } catch (Exception var4) {
         System.out.println("[NPCFW] PartyLinkManager split player group error: " + var4.getMessage());
      }

      return var1;
   }

   private static void moveGroup(String var0, String var1) {
      var0 = normalizeGroupId(var0);
      var1 = normalizeGroupId(var1);
      if (!var0.equals(var1)) {
         try {
            for (IsoNPC var3 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var3 != null && !var3.isDead() && NPCManager.isActivePartyMember(var3) && var0.equals(getGroupId(var3))) {
                  setGroupId(var3, var1);
               }
            }
         } catch (Exception var4) {
            System.out.println("[NPCFW] PartyLinkManager move group error: " + var4.getMessage());
         }
      }
   }

   public static void ensureLinkedDefault(IsoNPC var0, IsoMovingObject var1) {
      if (var0 != null) {
         NPCData var2 = var0.getNPCData();
         if (var2 != null) {
            if (var2.partyLinkGroupId == null || var2.partyLinkGroupId.isEmpty()) {
               var2.partyLinkGroupId = getGroupId(var1);
               PartyFormation.get(var1).setMember(var0);
               if (var1 instanceof IsoPlayer) {
                  CQBMode.setEnabled(var0, CQBMode.isEnabled((IsoPlayer)var1));
               }
            }
         }
      }
   }

   public static int syncNPCFollowersToLeader(IsoMovingObject var0, IsoNPC var1) {
      if (var0 == null) {
         return 0;
      } else {
         int var2 = 0;

         try {
            for (IsoNPC var4 : NPCManager.getInstance().getPhasedInNPCs()) {
               if (var4 != null
                  && var4 != var1
                  && var4 != var0
                  && !var4.isDead()
                  && NPCManager.isActivePartyMember(var4)
                  && !PartyCommandCoordinator.isActive(var4)
                  && !NPCVehicleDriver.isDriving(var4)) {
                  Blackboard var5 = var4.getBlackboard();
                  if (var5 == null || var5.getOrder() != Blackboard.OrderType.ENTER_VEHICLE && var5.getOrder() != Blackboard.OrderType.EXIT_VEHICLE) {
                     if (isLinkedToLeader(var4, var0)) {
                        if (var5 == null || var5.getOrder() != Blackboard.OrderType.FOLLOW || var5.getFollowTarget() != var0) {
                           var4.setOrderFollow(var0, canFollowWithTimedAction(var4));
                           var2++;
                        }
                     } else if (detachUnlinkedFollow(var4)) {
                        var2++;
                     }
                  }
               }
            }
         } catch (Exception var6) {
            System.out.println("[NPCFW] PartyLinkManager sync error: " + var6.getMessage());
         }

         return var2;
      }
   }

   static boolean detachUnlinkedFollow(IsoNPC var0) {
      Blackboard var1 = var0 != null ? var0.getBlackboard() : null;
      if (var1 != null && var1.getOrder() == Blackboard.OrderType.FOLLOW && !keepsOwnGroupFollow(var0)) {
         var1.setOrder(Blackboard.OrderType.STAY);
         var1.setFollowTarget(null);
         return true;
      } else {
         return false;
      }
   }

   static boolean canFollowWithTimedAction(IsoPlayer var0) {
      if (var0 != null && !var0.isSitOnGround() && !var0.isSittingOnFurniture() && VehicleAccess.hasTimedActions(var0)) {
         for (BaseAction var2 : var0.getCharacterActions()) {
            if (var2 == null || var2.stopOnWalk || var2.blockMovementEtc || var2.pathfinding) {
               return false;
            }
         }

         return true;
      } else {
         return false;
      }
   }

   private static boolean keepsOwnGroupFollow(IsoNPC var0) {
      if (var0 == null) {
         return false;
      } else {
         Blackboard var1 = var0.getBlackboard();
         if (var1 != null && var1.getOrder() == Blackboard.OrderType.FOLLOW) {
            IsoMovingObject var2 = var1.getFollowTarget();
            if (var2 == null || var2 == var0 || !areLinked(var0, var2)) {
               return false;
            } else if (!(var2 instanceof IsoPlayer)) {
               return true;
            } else {
               IsoPlayer var3 = (IsoPlayer)var2;
               return var3.isAlive() && !var3.isDead();
            }
         } else {
            return false;
         }
      }
   }

   private static void setGroupId(IsoNPC var0, String var1) {
      if (var0 != null) {
         NPCData var2 = var0.getNPCData();
         if (var2 != null) {
            var2.partyLinkGroupId = normalizeGroupId(var1);
         }
      }
   }

   private static String normalizeGroupId(String var0) {
      return var0 != null && !var0.isEmpty() ? var0 : "PLAYER";
   }

   private static String uniqueGroupId(IsoNPC var0) {
      String var1 = var0 != null ? var0.getNPCId() : null;
      if (var1 == null || var1.isEmpty()) {
         var1 = String.valueOf(System.identityHashCode(var0));
      }

      return "NPC:" + var1;
   }

   private static synchronized String uniqueUnlinkGroupId(IsoNPC var0) {
      unlinkGroupCounter++;
      return uniqueGroupId(var0) + ":UNLINK:" + System.currentTimeMillis() + ":" + System.nanoTime() + ":" + unlinkGroupCounter;
   }

   private static boolean isPartyLinkCharacter(Object var0) {
      if (var0 == null) {
         return false;
      } else if (!(var0 instanceof IsoNPC)) {
         return var0 instanceof IsoPlayer;
      } else {
         IsoNPC var1 = (IsoNPC)var0;
         return NPCManager.isActivePartyMember(var1) || NPCPossession.isControlledCharacter(var1) || NPCPossession.isAIControlledOriginal(var1);
      }
   }
}
