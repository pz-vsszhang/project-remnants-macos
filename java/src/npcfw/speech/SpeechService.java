package npcfw.speech;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadPoolExecutor.AbortPolicy;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

public final class SpeechService {
   public static final int MAX_RECORDING_SECONDS = 12;
   static final long MIN_RECORDING_MS = 350L;
   private static final int MAX_PENDING_RESULTS = 8;
   private static volatile SpeechService instance;
   private final Recorder recorder;
   private final Transcriber transcriber;
   private final MicStream mic;
   private final Supplier<UtteranceDetector.Settings> detectorSettings;
   private final ThreadPoolExecutor worker;
   private SpeechService.State state = SpeechService.State.IDLE;
   private String requestId;
   private AtomicReference<SpeechService.Outcome> slot;
   private List<String> names = new ArrayList<>();
   private HandsFreeSession handsFree;
   private volatile List<String> handsFreeNames = new ArrayList<>();
   private volatile int generation;
   private final ArrayDeque<SpeechService.Outcome> heard = new ArrayDeque<>();
   private final AtomicInteger transcribing = new AtomicInteger();

   public SpeechService(Recorder var1, Transcriber var2) {
      this(var1, var2, null, null);
   }

   public SpeechService(Recorder var1, Transcriber var2, MicStream var3, Supplier<UtteranceDetector.Settings> var4) {
      this.recorder = var1;
      this.transcriber = var2;
      this.mic = var3;
      this.detectorSettings = var4;
      this.worker = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(4), var0 -> {
         Thread var1x = new Thread(var0, "NPCFW-Speech");
         var1x.setDaemon(true);
         return var1x;
      }, new AbortPolicy());
   }

   public static SpeechService getInstance() {
      SpeechService var0 = instance;
      if (var0 == null) {
         synchronized (SpeechService.class) {
            var0 = instance;
            if (var0 == null) {
               JavaSoundRecorder var2 = new JavaSoundRecorder(12);
               var0 = new SpeechService(var2, new WhisperTranscriber(), var2, () -> SpeechSettings.load().detector());
               instance = var0;
            }
         }
      }

      return var0;
   }

   public synchronized SpeechService.Reply status() {
      String var1 = this.transcriber.unavailableReason();
      return var1 == null ? SpeechService.Reply.of("OK", true) : new SpeechService.Reply("UNAVAILABLE", var1, "", "", false);
   }

   public void warmup() {
      this.transcriber.warmup();
   }

   public synchronized SpeechService.Reply start(List<String> var1) {
      this.stopHandsFreeLocked();
      this.resetLocked();
      String var2 = this.transcriber.unavailableReason();
      if (var2 != null) {
         return SpeechService.Reply.error(var2);
      } else {
         this.transcriber.warmup();

         try {
            this.recorder.start();
         } catch (SpeechException var4) {
            return SpeechService.Reply.error(var4.getMessage());
         }

         this.names = var1 == null ? new ArrayList<>() : new ArrayList<>(var1);
         this.state = SpeechService.State.LISTENING;
         return SpeechService.Reply.of("LISTENING", true);
      }
   }

   public synchronized SpeechService.Reply stop() {
      if (this.state != SpeechService.State.LISTENING) {
         return SpeechService.Reply.error(SpeechText.notListening());
      } else {
         Capture var1;
         try {
            var1 = this.recorder.stop();
         } catch (SpeechException var7) {
            this.state = SpeechService.State.IDLE;
            return SpeechService.Reply.error(var7.getMessage());
         }

         this.state = SpeechService.State.IDLE;
         if (var1.millis < 350L) {
            return SpeechService.Reply.of("EMPTY", true);
         } else if (TranscriptCleaner.isSilent(var1)) {
            return SpeechService.Reply.error(SpeechText.microphoneSilent());
         } else {
            byte[] var2 = WavEncoder.encode(var1.pcm, 16000);
            String var3 = SpeechPrompt.build(this.names);
            AtomicReference var4 = new AtomicReference();

            try {
               this.worker.execute(() -> var4.set(this.run(var2, var3, var1)));
            } catch (RejectedExecutionException var6) {
               return SpeechService.Reply.error(SpeechText.recognitionFailed());
            }

            this.slot = var4;
            this.requestId = UUID.randomUUID().toString();
            this.state = SpeechService.State.TRANSCRIBING;
            return new SpeechService.Reply("TRANSCRIBING", "", this.requestId, "", true);
         }
      }
   }

   public synchronized SpeechService.Reply poll(String var1) {
      if (this.state == SpeechService.State.TRANSCRIBING && Objects.equals(var1, this.requestId)) {
         SpeechService.Outcome var2 = this.slot.get();
         if (var2 == null) {
            return SpeechService.Reply.of("PENDING", true);
         } else {
            this.state = SpeechService.State.IDLE;
            this.requestId = null;
            this.slot = null;
            if (var2.error != null) {
               return SpeechService.Reply.error(var2.error);
            } else {
               return var2.text.isEmpty() ? SpeechService.Reply.of("EMPTY", true) : new SpeechService.Reply("READY", "", "", var2.text, true);
            }
         }
      } else {
         return SpeechService.Reply.error(SpeechText.unknownRequest());
      }
   }

   public synchronized SpeechService.Reply cancel(String var1) {
      this.resetLocked();
      return SpeechService.Reply.of("OK", true);
   }

   public synchronized SpeechService.Reply listenStart(List<String> var1) {
      if (this.mic == null) {
         return SpeechService.Reply.error(SpeechText.noMicrophone());
      } else {
         this.handsFreeNames = var1 == null ? new ArrayList<>() : new ArrayList<>(var1);
         if (this.handsFree != null) {
            return SpeechService.Reply.of("LISTENING", true);
         } else {
            this.resetLocked();
            String var2 = this.transcriber.unavailableReason();
            if (var2 != null) {
               return SpeechService.Reply.error(var2);
            } else {
               this.transcriber.warmup();
               UtteranceDetector.Settings var3 = this.detectorSettings == null ? new UtteranceDetector.Settings() : this.detectorSettings.get();
               HandsFreeSession var4 = new HandsFreeSession(this.mic, new UtteranceDetector(var3), new HandsFreeSession.Listener() {
                  @Override
                  public void onUtterance(Capture var1) {
                     SpeechService.this.onUtterance(var1);
                  }

                  @Override
                  public void onSpeechStart() {
                     SpeechService.this.transcriber.warmup();
                  }
               });
               this.generation++;
               synchronized (this.heard) {
                  this.heard.clear();
               }

               try {
                  var4.start();
               } catch (SpeechException var7) {
                  return SpeechService.Reply.error(var7.getMessage());
               }

               this.handsFree = var4;
               return SpeechService.Reply.of("LISTENING", true);
            }
         }
      }
   }

   public synchronized SpeechService.Reply listenPoll() {
      HandsFreeSession var1 = this.handsFree;
      if (var1 == null) {
         return SpeechService.Reply.of("IDLE", true);
      } else {
         String var2 = var1.failure();
         if (var2 != null) {
            this.stopHandsFreeLocked();
            return new SpeechService.Reply("STOPPED", var2, "", "", false);
         } else {
            SpeechService.Outcome var3;
            synchronized (this.heard) {
               var3 = this.heard.pollFirst();
            }

            if (var3 != null) {
               return var3.error != null ? SpeechService.Reply.error(var3.error) : new SpeechService.Reply("READY", "", "", var3.text, true);
            } else if (var1.hearing()) {
               return SpeechService.Reply.of("HEARING", true);
            } else {
               return this.transcribing.get() > 0 ? SpeechService.Reply.of("TRANSCRIBING", true) : SpeechService.Reply.of("LISTENING", true);
            }
         }
      }
   }

   public synchronized SpeechService.Reply listenStop() {
      this.stopHandsFreeLocked();
      return SpeechService.Reply.of("OK", true);
   }

   public synchronized void shutdown() {
      this.stopHandsFreeLocked();
      this.resetLocked();
      this.transcriber.shutdown();
   }

   private void onUtterance(Capture var1) {
      if (var1.millis >= 350L) {
         int var2 = this.generation;
         byte[] var3 = WavEncoder.encode(var1.pcm, 16000);
         String var4 = SpeechPrompt.build(this.handsFreeNames);
         this.transcribing.incrementAndGet();

         try {
            this.worker.execute(() -> {
               try {
                  SpeechService.Outcome var5 = this.run(var3, var4, var1);
                  boolean var6x = var5.error != null || !var5.text.isEmpty();
                  if (var6x && var2 == this.generation) {
                     synchronized (this.heard) {
                        if (this.heard.size() >= 8) {
                           this.heard.pollFirst();
                        }

                        this.heard.addLast(var5);
                     }
                  }
               } finally {
                  this.transcribing.decrementAndGet();
               }
            });
         } catch (RejectedExecutionException var6) {
            this.transcribing.decrementAndGet();
         }
      }
   }

   private SpeechService.Outcome run(byte[] var1, String var2, Capture var3) {
      try {
         String var4 = this.transcriber.transcribe(var1, var2);
         return new SpeechService.Outcome(TranscriptCleaner.clean(var4, var3), null);
      } catch (SpeechException var5) {
         return new SpeechService.Outcome("", var5.getMessage());
      } catch (RuntimeException var6) {
         System.out.println("[NPCFW][Speech] unexpected failure: " + var6);
         return new SpeechService.Outcome("", SpeechText.recognitionFailed());
      }
   }

   private void stopHandsFreeLocked() {
      HandsFreeSession var1 = this.handsFree;
      this.handsFree = null;
      this.generation++;
      if (var1 != null) {
         var1.stop();
      }

      synchronized (this.heard) {
         this.heard.clear();
      }
   }

   private void resetLocked() {
      if (this.state == SpeechService.State.LISTENING) {
         this.recorder.cancel();
      }

      this.state = SpeechService.State.IDLE;
      this.requestId = null;
      this.slot = null;
   }

   private static final class Outcome {
      final String text;
      final String error;

      Outcome(String var1, String var2) {
         this.text = var1;
         this.error = var2;
      }
   }

   public static final class Reply {
      public final String status;
      public final String reason;
      public final String requestId;
      public final String text;
      public final boolean available;

      Reply(String var1, String var2, String var3, String var4, boolean var5) {
         this.status = var1;
         this.reason = var2 == null ? "" : var2;
         this.requestId = var3 == null ? "" : var3;
         this.text = var4 == null ? "" : var4;
         this.available = var5;
      }

      static SpeechService.Reply of(String var0, boolean var1) {
         return new SpeechService.Reply(var0, "", "", "", var1);
      }

      static SpeechService.Reply error(String var0) {
         return new SpeechService.Reply("ERROR", var0, "", "", false);
      }
   }

   private static enum State {
      IDLE,
      LISTENING,
      TRANSCRIBING;
   }
}
