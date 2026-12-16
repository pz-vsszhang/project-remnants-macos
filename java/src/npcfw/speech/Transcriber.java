package npcfw.speech;

public interface Transcriber {
   String unavailableReason();

   void warmup();

   String transcribe(byte[] var1, String var2) throws SpeechException;

   void shutdown();
}
