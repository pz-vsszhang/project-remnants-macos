package npcfw.core;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.security.CodeSource;
import java.util.Date;

public final class NPCFWAgent {
   private static final String STARTUP_LOG = "NPCFW_agent_startup.log";
   private static final String PATCH_LOG = "NPCFW_patch_log.txt";
   private static final String PATCH_ERROR_LOG = "NPCFW_patch_error.txt";

   private NPCFWAgent() {
   }

   public static void premain(String var0, Instrumentation var1) {
      start("javaagent", var0, var1);
   }

   public static boolean isStarted() {
      return System.getProperty("npcfw.agent.loader") != null;
   }

   public static void start(String var0, String var1, Instrumentation var2) {
      if (var2 == null) {
         log("Cannot start through " + var0 + ": Java instrumentation is unavailable.");
      } else {
         synchronized (System.getProperties()) {
            if (isStarted()) {
               log("Ignoring duplicate " + var0 + " startup; owner=" + System.getProperty("npcfw.agent.loader"));
               return;
            }

            System.setProperty("npcfw.agent.loader", var0);
            System.setProperty("npcfw.agent.state", "starting");
         }

         resetLogs();
         System.setProperty("npcfw.agent.entryLogged", "true");
         log("agent shim entered through " + var0 + " at " + new Date());
         logEnvironment(var1, var2);

         try {
            installCreatorCodecs(var2);
            Class var3 = Class.forName("npcfw.core.NPCBootstrap", true, NPCFWAgent.class.getClassLoader());
            Method var8 = var3.getMethod("premain", String.class, Instrumentation.class);
            var8.invoke(null, var1, var2);
            System.setProperty("npcfw.agent.state", "ready");
            log("NPCBootstrap returned normally.");
         } catch (InvocationTargetException var5) {
            System.setProperty("npcfw.agent.state", "failed");
            Object var4 = var5.getCause() != null ? var5.getCause() : var5;
            logThrowable("NPCBootstrap threw during premain", (Throwable)var4);
            writeFatalBackup((Throwable)var4);
         } catch (Throwable var6) {
            System.setProperty("npcfw.agent.state", "failed");
            logThrowable("NPCBootstrap failed to load/invoke", var6);
            writeFatalBackup(var6);
         }
      }
   }

   public static void premain(String var0) {
      premain(var0, null);
   }

   private static void installCreatorCodecs(Instrumentation var0) throws Exception {
      Class var1 = Class.forName("npcfw.patch.OmniCreatorCodecPatch", true, NPCFWAgent.class.getClassLoader());
      boolean var2 = var0.isRetransformClassesSupported();
      var0.addTransformer((ClassFileTransformer)var1.getDeclaredConstructor().newInstance(), var2);
      log("Omni creator codecs registered before game bootstrap.");
      int var3 = 0;

      for (Class var7 : var0.getAllLoadedClasses()) {
         if (var7.getName().startsWith("zombie.") && var0.isModifiableClass(var7)) {
            if (!var2) {
               throw new IllegalStateException("Loaded game classes require Java retransformation support");
            }

            var0.retransformClasses(var7);
            var3++;
         }
      }

      log("Creator codec catch-up completed for " + var3 + " loaded game classes.");
   }

   private static void logEnvironment(String var0, Instrumentation var1) {
      log("agentArgs=" + var0);
      log("user.dir=" + safeProperty("user.dir"));
      log("user.home=" + safeProperty("user.home"));
      log("java.version=" + safeProperty("java.version"));
      log("java.vendor=" + safeProperty("java.vendor"));
      log("java.home=" + safeProperty("java.home"));
      log("java.class.version=" + safeProperty("java.class.version"));
      log("os.name=" + safeProperty("os.name"));
      log("os.arch=" + safeProperty("os.arch"));
      log("os.version=" + safeProperty("os.version"));
      log("instrumentation.present=" + (var1 != null));
      log("startupLog.cwd=" + new File("NPCFW_agent_startup.log").getAbsolutePath());
      File var2 = getUserLogFile("NPCFW_agent_startup.log");
      if (var2 != null) {
         log("startupLog.user=" + var2.getAbsolutePath());
      }

      try {
         CodeSource var3 = NPCFWAgent.class.getProtectionDomain().getCodeSource();
         if (var3 != null && var3.getLocation() != null) {
            log("agent.codeSource=" + var3.getLocation());

            try {
               File var4 = new File(var3.getLocation().toURI());
               log("agent.file=" + var4.getAbsolutePath() + " exists=" + var4.exists() + " length=" + (var4.exists() ? var4.length() : -1L));
            } catch (Throwable var5) {
               logThrowable("agent file inspection failed", var5);
            }
         } else {
            log("agent.codeSource=<null>");
         }
      } catch (Throwable var6) {
         logThrowable("agent codeSource inspection failed", var6);
      }
   }

   private static String safeProperty(String var0) {
      try {
         return System.getProperty(var0, "");
      } catch (Throwable var2) {
         return "<error:" + var2.getClass().getName() + ">";
      }
   }

   private static void resetLogs() {
      truncateLog(new File("NPCFW_agent_startup.log"));
      File var0 = getUserLogFile("NPCFW_agent_startup.log");
      if (var0 != null) {
         truncateLog(var0);
      }

      truncateLog(new File("NPCFW_patch_log.txt"));
      truncateLog(new File("NPCFW_patch_error.txt"));
   }

   private static void log(String var0) {
      String var1 = "[NPCFW] " + var0;

      try {
         System.out.println(var1);
      } catch (Throwable var3) {
      }

      appendLine(new File("NPCFW_agent_startup.log"), var1);
      File var2 = getUserLogFile("NPCFW_agent_startup.log");
      if (var2 != null) {
         appendLine(var2, var1);
      }

      appendLine(new File("NPCFW_patch_log.txt"), var1);
   }

   private static void logThrowable(String var0, Throwable var1) {
      String var2 = var0 + ": " + var1.getClass().getName() + ": " + var1.getMessage();
      log(var2);

      try {
         StringWriter var3 = new StringWriter();
         PrintWriter var4 = new PrintWriter(var3);
         var1.printStackTrace(var4);
         var4.flush();
         appendRaw(new File("NPCFW_agent_startup.log"), var3.toString());
         File var5 = getUserLogFile("NPCFW_agent_startup.log");
         if (var5 != null) {
            appendRaw(var5, var3.toString());
         }

         appendRaw(new File("NPCFW_patch_log.txt"), var3.toString());
      } catch (Throwable var6) {
      }
   }

   private static void writeFatalBackup(Throwable var0) {
      try {
         PrintWriter var1 = new PrintWriter(new File("NPCFW_patch_error.txt"));

         try {
            var1.println("[NPCFW] FATAL ERROR in agent shim:");
            var0.printStackTrace(var1);
         } catch (Throwable var5) {
            try {
               var1.close();
            } catch (Throwable var4) {
               var5.addSuppressed(var4);
            }

            throw var5;
         }

         var1.close();
      } catch (Throwable var6) {
      }
   }

   private static File getUserLogFile(String var0) {
      try {
         String var1 = System.getProperty("user.home");
         if (var1 != null && !var1.trim().isEmpty()) {
            File var2 = new File(var1, "Zomboid");
            if (!var2.exists()) {
               var2.mkdirs();
            }

            return new File(var2, var0);
         } else {
            return null;
         }
      } catch (Throwable var3) {
         return null;
      }
   }

   private static void truncateLog(File var0) {
      try {
         File var1 = var0.getParentFile();
         if (var1 != null && !var1.exists()) {
            var1.mkdirs();
         }

         PrintWriter var2 = new PrintWriter(var0);
         var2.close();
      } catch (Throwable var3) {
      }
   }

   private static void appendLine(File var0, String var1) {
      appendRaw(var0, var1 + System.lineSeparator());
   }

   private static void appendRaw(File var0, String var1) {
      try {
         File var2 = var0.getParentFile();
         if (var2 != null && !var2.exists()) {
            var2.mkdirs();
         }

         FileWriter var3 = new FileWriter(var0, true);

         try {
            var3.write(var1);
         } catch (Throwable var7) {
            try {
               var3.close();
            } catch (Throwable var6) {
               var7.addSuppressed(var6);
            }

            throw var7;
         }

         var3.close();
      } catch (Throwable var8) {
      }
   }
}
