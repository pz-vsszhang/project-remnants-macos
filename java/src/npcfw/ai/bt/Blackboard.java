package npcfw.ai.bt;

import java.util.HashMap;
import npcfw.ai.NPCClassification;
import zombie.characters.IsoGameCharacter;
import zombie.iso.IsoMovingObject;

public class Blackboard {
   private final HashMap<String, Object> data = new HashMap<>();
   private NPCClassification classification = NPCClassification.INDEPENDENT;
   private Blackboard.OrderType currentOrder = Blackboard.OrderType.NONE;
   private IsoMovingObject followTarget;
   private float guardX;
   private float guardY;
   private float guardZ;
   private Object vehicleTarget;
   private int vehicleSeat = -1;

   public NPCClassification getClassification() {
      return this.classification;
   }

   public void setClassification(NPCClassification var1) {
      this.classification = var1;
   }

   public void setOrder(Blackboard.OrderType var1) {
      this.currentOrder = var1;
   }

   public Blackboard.OrderType getOrder() {
      return this.currentOrder;
   }

   public void setFollowTarget(IsoMovingObject var1) {
      this.followTarget = var1;
   }

   public IsoMovingObject getFollowTarget() {
      return this.followTarget;
   }

   public void setGuardPosition(float var1, float var2, float var3) {
      this.guardX = var1;
      this.guardY = var2;
      this.guardZ = var3;
   }

   public float getGuardX() {
      return this.guardX;
   }

   public float getGuardY() {
      return this.guardY;
   }

   public float getGuardZ() {
      return this.guardZ;
   }

   public void setVehicleOrder(Object var1, int var2) {
      this.vehicleTarget = var1;
      this.vehicleSeat = var2;
   }

   public Object getVehicleTarget() {
      return this.vehicleTarget;
   }

   public int getVehicleSeat() {
      return this.vehicleSeat;
   }

   public void clearVehicleOrder() {
      this.vehicleTarget = null;
      this.vehicleSeat = -1;
      this.data.remove("vehicle.enter.selectedSeat");
   }

   public void set(String var1, Object var2) {
      this.data.put(var1, var2);
   }

   public Object get(String var1) {
      return this.data.get(var1);
   }

   public boolean has(String var1) {
      return this.data.containsKey(var1) && this.data.get(var1) != null;
   }

   public void remove(String var1) {
      this.data.remove(var1);
   }

   public float getFloat(String var1, float var2) {
      Object var3 = this.data.get(var1);
      return var3 instanceof Number ? ((Number)var3).floatValue() : var2;
   }

   public int getInt(String var1, int var2) {
      Object var3 = this.data.get(var1);
      return var3 instanceof Number ? ((Number)var3).intValue() : var2;
   }

   public long getLong(String var1, long var2) {
      Object var4 = this.data.get(var1);
      return var4 instanceof Number ? ((Number)var4).longValue() : var2;
   }

   public boolean getBool(String var1, boolean var2) {
      Object var3 = this.data.get(var1);
      return var3 instanceof Boolean ? (Boolean)var3 : var2;
   }

   public String getString(String var1, String var2) {
      Object var3 = this.data.get(var1);
      return var3 instanceof String ? (String)var3 : var2;
   }

   public IsoMovingObject getMovingObject(String var1) {
      Object var2 = this.data.get(var1);
      return var2 instanceof IsoMovingObject ? (IsoMovingObject)var2 : null;
   }

   public IsoGameCharacter getCombatTarget() {
      Object var1 = this.data.get("bestTarget");
      return var1 instanceof IsoGameCharacter ? (IsoGameCharacter)var1 : null;
   }

   public void clearSensorData() {
      this.data.remove("nearestEnemy");
      this.data.remove("enemyDistance");
      this.data.remove("enemyCount");
      this.data.remove("zombieThreats");
      this.data.remove("hasWeapon");
   }

   public void reset() {
      this.data.clear();
      this.classification = NPCClassification.INDEPENDENT;
      this.currentOrder = Blackboard.OrderType.NONE;
      this.followTarget = null;
      this.vehicleTarget = null;
      this.vehicleSeat = -1;
      this.guardX = this.guardY = this.guardZ = 0.0F;
   }

   public static enum OrderType {
      NONE,
      FOLLOW,
      GUARD,
      STAY,
      ENTER_VEHICLE,
      EXIT_VEHICLE;
   }
}
