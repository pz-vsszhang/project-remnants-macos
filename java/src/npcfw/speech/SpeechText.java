package npcfw.speech;

import npcfw.core.NPCTranslation;

final class SpeechText {
   private SpeechText() {
   }

   static String engineMissing() {
      return NPCTranslation.text(
         "IGUI_NPCFW_Speech_EngineMissing", "The speech engine is not installed. Install voice input from the Project Remnants Setup app."
      );
   }

   static String modelMissing() {
      return NPCTranslation.text("IGUI_NPCFW_Speech_ModelMissing", "No speech model is installed. Install one from the Project Remnants Setup app.");
   }

   static String noMicrophone() {
      return NPCTranslation.text("IGUI_NPCFW_Speech_NoMicrophone", "No microphone was found.");
   }

   static String microphoneBusy() {
      return NPCTranslation.text("IGUI_NPCFW_Speech_MicrophoneBusy", "The microphone is unavailable or in use by another program.");
   }

   static String microphoneLost() {
      return NPCTranslation.text("IGUI_NPCFW_Speech_MicrophoneLost", "The microphone stopped working. Switch Voice off and on to try again.");
   }

   static String microphoneSilent() {
      return NPCTranslation.text(
         "IGUI_NPCFW_Speech_MicrophoneSilent", "The microphone is silent. Check the Windows microphone privacy settings and the default input device."
      );
   }

   static String engineFailed() {
      return NPCTranslation.text("IGUI_NPCFW_Speech_EngineFailed", "The speech engine could not start.");
   }

   static String recognitionFailed() {
      return NPCTranslation.text("IGUI_NPCFW_Speech_RecognitionFailed", "Speech recognition failed.");
   }

   static String notListening() {
      return NPCTranslation.text("IGUI_NPCFW_Speech_NotListening", "Not recording.");
   }

   static String unknownRequest() {
      return NPCTranslation.text("IGUI_NPCFW_Speech_UnknownRequest", "Unknown speech request.");
   }
}
