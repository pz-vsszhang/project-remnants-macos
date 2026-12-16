package npcfw.speech;

public interface Recorder {
   void start() throws SpeechException;

   Capture stop() throws SpeechException;

   void cancel();
}
