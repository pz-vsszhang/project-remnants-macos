package npcfw.speech;

import java.util.List;

final class HandsFreeSession {
   private final MicStream mic;
   private final UtteranceDetector detector;
   private final HandsFreeSession.Listener listener;
   private volatile boolean closed;

   HandsFreeSession(MicStream var1, UtteranceDetector var2, HandsFreeSession.Listener var3) {
      this.mic = var1;
      this.detector = var2;
      this.listener = var3;
   }

   void start() throws SpeechException {
      this.mic.open(this::onChunk);
   }

   void stop() {
      this.closed = true;
      this.mic.close();
      this.detector.reset();
   }

   boolean hearing() {
      return this.detector.hearing();
   }

   double level() {
      return this.detector.level();
   }

   String failure() {
      return this.mic.failure();
   }

   private void onChunk(byte[] var1) {
      if (!this.closed) {
         boolean var2 = this.detector.hearing();
         List<Capture> var3 = this.detector.feed(var1);
         if (!var2 && (this.detector.hearing() || !var3.isEmpty())) {
            this.listener.onSpeechStart();
         }

         for (Capture var5 : var3) {
            this.listener.onUtterance(var5);
         }
      }
   }

   interface Listener {
      void onUtterance(Capture var1);

      default void onSpeechStart() {
      }
   }
}
