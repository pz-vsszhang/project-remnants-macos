package npcfw.speech;

public interface MicStream {
   void open(MicStream.Sink var1) throws SpeechException;

   void close();

   String failure();

   public interface Sink {
      void accept(byte[] var1);
   }
}
