package npcfw.debug;

import java.io.File;
import java.io.FileWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.Locale;
import npcfw.ai.bt.Blackboard;
import npcfw.core.IsoNPC;
import npcfw.core.NPCPossession;
import npcfw.core.PartyLinkManager;
import npcfw.core.PlayerAIController;
import zombie.characters.IsoPlayer;
import zombie.pathfind.PathFindBehavior2;
import zombie.vehicles.BaseVehicle;

public final class VehicleEntryDebug {
   private static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("npcfw.vehicleEntryDebug", "false"));
   private static final Object LOCK = new Object();
   private static final String FILE_NAME = "NPCFW_vehicle_entry_debug.log";
   private static boolean sessionStarted = false;

   private VehicleEntryDebug() {
   }

   public static void log(String var0, String var1) {
      log("[" + var0 + "] " + var1);
   }

   public static void log(String var0) {
      if (ENABLED) {
         emit("[NPCFW-VEHICLE]", var0);
      }
   }

   private static void emit(String var0, String var1) {
      if (var1 == null) {
         var1 = "null";
      }

      String var2 = var0 + " " + timestamp() + " " + var1;
      synchronized (LOCK) {
         ensureSessionStarted();
         append(var2 + System.lineSeparator());
      }

      try {
         System.out.println(var2);
      } catch (Throwable var5) {
      }
   }

   public static String getPath() {
      File var0 = getLogFile();
      return var0 != null ? var0.getAbsolutePath() : "NPCFW_vehicle_entry_debug.log";
   }

   public static String character(Object var0) {
      if (var0 == null) {
         return "character=null";
      } else {
         StringBuilder var1 = new StringBuilder();
         var1.append(var0.getClass().getSimpleName()).append("@").append(Integer.toHexString(System.identityHashCode(var0)));
         Object var2 = call(var0, "getNPCId");
         if (var2 != null) {
            var1.append(" npcId=").append(var2);
         }

         Object var3 = call(var0, "getUsername");
         if (var3 != null) {
            var1.append(" username=").append(var3);
         }

         if (var0 instanceof IsoPlayer) {
            IsoPlayer var4 = (IsoPlayer)var0;

            try {
               var1.append(" pnum=").append(var4.getPlayerNum());
            } catch (Throwable var16) {
            }

            try {
               var1.append(" local=").append(var4.isLocalPlayer());
            } catch (Throwable var15) {
            }

            try {
               var1.append(" npc=").append(var4.isNpc());
            } catch (Throwable var14) {
            }

            try {
               var1.append(" dead=").append(var4.isDead());
            } catch (Throwable var13) {
            }

            try {
               var1.append(" pos=").append(format(var4.getX())).append(",").append(format(var4.getY())).append(",").append(format(var4.getZ()));
            } catch (Throwable var12) {
            }

            try {
               BaseVehicle var5 = var4.getVehicle();
               var1.append(" currentVehicle=").append(var5 == null ? "nil" : vehicleId(var5));
               if (var5 != null) {
                  var1.append(" seat=").append(call(var5, "getSeat", var4));
               }
            } catch (Throwable var11) {
            }

            try {
               var1.append(" group=").append(PartyLinkManager.getGroupId(var4));
            } catch (Throwable var10) {
            }

            try {
               Blackboard var17 = null;
               if (var4 instanceof IsoNPC) {
                  var17 = ((IsoNPC)var4).getBlackboard();
               } else if (NPCPossession.isAIControlledOriginal(var4)) {
                  PlayerAIController var6 = NPCPossession.getOriginalPlayerAI();
                  if (var6 != null) {
                     var17 = var6.getBlackboard();
                  }
               }

               if (var17 != null) {
                  var1.append(" order=")
                     .append(var17.getOrder())
                     .append(" follow=")
                     .append(reference(var17.getFollowTarget()))
                     .append(" vehicleTarget=")
                     .append(vehicleId(var17.getVehicleTarget()))
                     .append(" vehicleSeat=")
                     .append(var17.getVehicleSeat())
                     .append(" returnOrder=")
                     .append(var17.get("vehicle.returnOrder"));
               }
            } catch (Throwable var9) {
            }

            try {
               var1.append(" hasPath=").append(var4.hasPath());
               var1.append(" pathAction=").append(var4.isCurrentActionPathfinding());
            } catch (Throwable var8) {
            }

            try {
               if (var4.playerMoveDir != null) {
                  var1.append(" moveDir=").append(format(var4.playerMoveDir.x)).append(",").append(format(var4.playerMoveDir.y));
               }
            } catch (Throwable var7) {
            }
         }

         return var1.toString();
      }
   }

   public static String vehicle(Object var0) {
      if (var0 == null) {
         return "vehicle=null";
      } else {
         StringBuilder var1 = new StringBuilder();
         var1.append(var0.getClass().getSimpleName())
            .append("@")
            .append(Integer.toHexString(System.identityHashCode(var0)))
            .append(" id=")
            .append(vehicleId(var0));
         if (var0 instanceof BaseVehicle) {
            BaseVehicle var2 = (BaseVehicle)var0;

            try {
               Object var3 = call(var2, "getScriptName");
               if (var3 == null) {
                  Object var4 = call(var2, "getScript");
                  var3 = call(var4, "getName");
               }

               var1.append(" script=").append(var3);
            } catch (Throwable var8) {
            }

            try {
               var1.append(" pos=").append(format(var2.getX())).append(",").append(format(var2.getY())).append(",").append(format(var2.getZ()));
            } catch (Throwable var7) {
            }

            try {
               var1.append(" speed=").append(format(var2.getCurrentSpeedKmHour()));
            } catch (Throwable var6) {
            }

            try {
               var1.append(" maxSeats=").append(var2.getMaxPassengers());
            } catch (Throwable var5) {
            }
         }

         return var1.toString();
      }
   }

   public static String actionQueue(Object var0) {
      Object var1 = call(var0, "getCharacterActions");
      if (var1 == null) {
         return "actions=nil";
      } else {
         StringBuilder var2 = new StringBuilder();
         if (var1 instanceof Collection) {
            Collection var3 = (Collection)var1;
            var2.append("actions=").append(var3.size()).append("[");
            int var4 = 0;

            for (Object var6 : var3) {
               if (var4 > 0) {
                  var2.append(",");
               }

               if (var4 >= 6) {
                  var2.append("...");
                  break;
               }

               var2.append(var6 == null ? "nil" : var6.getClass().getSimpleName());
               var4++;
            }

            var2.append("]");
         } else {
            var2.append("actions=").append(var1.getClass().getSimpleName());
         }

         return var2.toString();
      }
   }

   public static String pathState(IsoPlayer var0) {
      if (var0 == null) {
         return "pathState=nil";
      } else {
         StringBuilder var1 = new StringBuilder();

         try {
            var1.append("hasPath=").append(var0.hasPath());
         } catch (Throwable var6) {
         }

         try {
            var1.append(" pathAction=").append(var0.isCurrentActionPathfinding());
         } catch (Throwable var5) {
         }

         try {
            PathFindBehavior2 var2 = var0.getPathFindBehavior2();
            if (var2 != null) {
               var1.append(" pfb=").append(var2.getClass().getSimpleName());
               Object var3 = field(var2, "pathNextX");
               Object var4 = field(var2, "pathNextY");
               if (var3 != null || var4 != null) {
                  var1.append(" next=").append(var3).append(",").append(var4);
               }
            } else {
               var1.append(" pfb=nil");
            }
         } catch (Throwable var7) {
         }

         var1.append(" ").append(actionQueue(var0));
         return var1.toString();
      }
   }

   public static String callSite() {
      StringBuilder var0 = new StringBuilder();

      try {
         int var1 = 0;

         for (StackTraceElement var5 : Thread.currentThread().getStackTrace()) {
            String var6 = var5.getClassName();
            if (var6.startsWith("npcfw.") && !var6.equals(VehicleEntryDebug.class.getName())) {
               if (var0.length() > 0) {
                  var0.append(" <- ");
               }

               var0.append(var6.substring(var6.lastIndexOf(46) + 1)).append('.').append(var5.getMethodName()).append(':').append(var5.getLineNumber());
               if (++var1 >= 4) {
                  break;
               }
            }
         }
      } catch (Throwable var7) {
      }

      return var0.length() > 0 ? var0.toString() : "unknown";
   }

   public static String exitState(IsoPlayer var0) {
      if (var0 == null) {
         return "exitState=nil";
      } else {
         StringBuilder var1 = new StringBuilder(character(var0)).append(" ").append(pathState(var0));
         Object var2 = call(var0, "getVehicle");
         append(var1, "seat", call(var2, "getSeat", var0));
         append(var1, "state", stateName(call(var0, "getCurrentState")));
         append(var1, "actionGroup", stateName(call(var0, "getActionGroup")));
         append(var1, "block", call(var0, "isBlockMovement"));
         append(var1, "ignore", call(var0, "isIgnoreMovement"));
         append(var1, "collidable", call(var0, "isCollidable"));
         append(var1, "pathing", call(var0, "isPathing"));
         append(var1, "deferred", call(var0, "isDeferredMovementEnabled"));
         append(var1, "testVehicle", vehicleId(call(var0, "getVehicle4TestCollision")));
         append(var1, "collisionObject", stateName(call(var0, "getCollidedObject")));

         try {
            var1.append(" vehicleVars=[enter=")
               .append(var0.getVariableBoolean("bEnteringVehicle"))
               .append(" exit=")
               .append(var0.getVariableBoolean("bExitingVehicle"))
               .append(" switch=")
               .append(var0.getVariableBoolean("bSwitchingSeat"))
               .append(" enterDone=")
               .append(var0.getVariableBoolean("EnterAnimationFinished"))
               .append(" exitDone=")
               .append(var0.getVariableBoolean("ExitAnimationFinished"))
               .append(" switchDone=")
               .append(var0.getVariableBoolean("SwitchSeatAnimationFinished"))
               .append("]");
         } catch (Throwable var4) {
         }

         Object var3 = call(var0, "getCurrentSquare");
         if (var3 != null) {
            var1.append(" square=").append(call(var3, "getX")).append(",").append(call(var3, "getY")).append(",").append(call(var3, "getZ"));
         }

         return var1.toString();
      }
   }

   public static String throwable(Throwable var0) {
      return var0 == null ? "throwable=nil" : var0.getClass().getName() + ": " + var0.getMessage();
   }

   private static void ensureSessionStarted() {
      if (!sessionStarted) {
         sessionStarted = true;
         append(System.lineSeparator() + "================ VEHICLE ENTRY DEBUG SESSION " + timestamp() + " ================" + System.lineSeparator());
      }
   }

   private static void append(String var0) {
      File var1 = getLogFile();
      if (var1 != null) {
         try {
            File var2 = var1.getParentFile();
            if (var2 != null && !var2.exists()) {
               var2.mkdirs();
            }

            try (FileWriter var3 = new FileWriter(var1, true)) {
               var3.write(var0);
            }
         } catch (Throwable var8) {
         }
      }
   }

   private static File getLogFile() {
      try {
         String var0 = System.getProperty("user.home");
         if (var0 != null && !var0.trim().isEmpty()) {
            return new File(new File(var0, "Zomboid"), "NPCFW_vehicle_entry_debug.log");
         }
      } catch (Throwable var1) {
      }

      return new File("NPCFW_vehicle_entry_debug.log");
   }

   private static String timestamp() {
      try {
         return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
      } catch (Throwable var1) {
         return Long.toString(System.currentTimeMillis());
      }
   }

   private static String vehicleId(Object var0) {
      if (var0 == null) {
         return "nil";
      } else {
         Object var1 = call(var0, "getId");
         return var1 != null ? String.valueOf(var1) : Integer.toHexString(System.identityHashCode(var0));
      }
   }

   private static String reference(Object var0) {
      if (var0 == null) {
         return "nil";
      } else {
         Object var1 = call(var0, "getNPCId");
         return (var1 != null ? "npc:" + var1 : var0.getClass().getSimpleName()) + "@" + Integer.toHexString(System.identityHashCode(var0));
      }
   }

   private static void append(StringBuilder var0, String var1, Object var2) {
      if (var2 != null) {
         var0.append(" ").append(var1).append("=").append(var2);
      }
   }

   private static String stateName(Object var0) {
      return var0 == null ? "nil" : var0.getClass().getSimpleName();
   }

   private static String format(float var0) {
      return String.format(Locale.US, "%.2f", var0);
   }

   private static Object field(Object var0, String var1) {
      if (var0 != null && var1 != null) {
         Class var2 = var0.getClass();

         while (var2 != null) {
            try {
               Field var3 = var2.getDeclaredField(var1);
               var3.setAccessible(true);
               return var3.get(var0);
            } catch (NoSuchFieldException var4) {
               var2 = var2.getSuperclass();
            } catch (Throwable var5) {
               return null;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   private static Object call(Object var0, String var1, Object... var2) {
      if (var0 != null && var1 != null) {
         try {
            for (Method var6 : var0.getClass().getMethods()) {
               if (var6.getName().equals(var1) && var6.getParameterTypes().length == var2.length) {
                  return var6.invoke(var0, var2);
               }
            }
         } catch (Throwable var7) {
         }

         return null;
      } else {
         return null;
      }
   }
}
