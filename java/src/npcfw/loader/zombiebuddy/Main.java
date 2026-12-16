package npcfw.loader.zombiebuddy;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import npcfw.core.NPCFWAgent;

public final class Main {
   private Main() {
   }

   public static void main(String[] var0) {
      if (!NPCFWAgent.isStarted()) {
         try {
            Class var1 = Class.forName("me.zed_0xff.zombie_buddy.Loader");

            Instrumentation var2;
            try {
               var2 = (Instrumentation)var1.getMethod("getInstrumentation").invoke(null);
            } catch (NoSuchMethodException var5) {
               Field var4 = var1.getDeclaredField("g_instrumentation");
               var4.setAccessible(true);
               var2 = (Instrumentation)var4.get(null);
            }

            NPCFWAgent.start("zombiebuddy", null, var2);
         } catch (LinkageError | ReflectiveOperationException var6) {
            throw new IllegalStateException(
               "Project Remnants could not access ZombieBuddy instrumentation. Update ZombieBuddy or use the Project Remnants setup app.", var6
            );
         }
      }
   }
}
