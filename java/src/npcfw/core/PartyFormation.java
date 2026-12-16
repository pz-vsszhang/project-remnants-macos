package npcfw.core;

import npcfw.data.NPCData;
import zombie.characters.IsoPlayer;

public enum PartyFormation {
   SINGLE_FILE,
   STAGGERED,
   WEDGE,
   TWO_COLUMNS;

   private static final String KEY = "npcfwPartyFormation";
   private static final PartyFormation[] CHOICES = values();

   public static PartyFormation parse(String var0) {
      if (var0 != null) {
         for (PartyFormation var4 : CHOICES) {
            if (var4.name().equalsIgnoreCase(var0)) {
               return var4;
            }
         }
      }

      return SINGLE_FILE;
   }

   public static PartyFormation get(Object var0) {
      if (var0 instanceof IsoNPC) {
         NPCData var2 = ((IsoNPC)var0).getNPCData();
         return var2 == null ? SINGLE_FILE : parse(var2.partyFormation);
      } else if (var0 instanceof IsoPlayer) {
         Object var1 = ((IsoPlayer)var0).getModData().rawget("npcfwPartyFormation");
         return parse(var1 instanceof String ? (String)var1 : null);
      } else {
         return SINGLE_FILE;
      }
   }

   public void setMember(Object var1) {
      if (var1 instanceof IsoNPC) {
         NPCData var2 = ((IsoNPC)var1).getNPCData();
         if (var2 != null) {
            var2.partyFormation = this.name();
         }
      } else if (var1 instanceof IsoPlayer) {
         ((IsoPlayer)var1).getModData().rawset("npcfwPartyFormation", this.name());
      }
   }

   public void setGroup(IsoPlayer var1) {
      String var2 = PartyLinkManager.getGroupId(var1);
      this.setMember(var1);

      for (NPCData var4 : NPCManager.getInstance().getAllNPCData()) {
         if (NPCManager.isActivePartyMember(var4) && !var4.isDead && var2.equals(var4.partyLinkGroupId)) {
            var4.partyFormation = this.name();
         }
      }

      IsoPlayer var8 = NPCPossession.getOriginalPlayer();
      if (var8 != null && PartyLinkManager.areLinked(var8, var1)) {
         this.setMember(var8);
      }

      for (IsoPlayer var7 : IsoPlayer.players) {
         if (var7 != null && PartyLinkManager.areLinked(var7, var1)) {
            this.setMember(var7);
         }
      }
   }

   public float back(int var1, float var2) {
      if (this == SINGLE_FILE) {
         return var2 + var1 * 1.25F;
      } else {
         return this == STAGGERED ? var2 + var1 * 1.0F : var2 + var1 / 2 * 1.25F;
      }
   }

   public float side(int var1) {
      return this == SINGLE_FILE ? 0.0F : ((var1 & 1) == 0 ? -1.0F : 1.0F) * (this == WEDGE ? 1.0F + var1 / 2 : 1.0F);
   }
}
