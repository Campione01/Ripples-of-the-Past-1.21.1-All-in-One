package com.cheaptrick.addon.text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The donor's whisper templates as lang keys; each takes the carrier's position as its only argument. */
public final class CheapTrickWhispers {
   public static final String POSITION = "cheaptrickaddon.whisper.position";
   public static final String OTHER_DIMENSION = "cheaptrickaddon.whisper.other_dimension";
   private static final int COUNT = 32;
   private static final List<String> TEMPLATES;

   private CheapTrickWhispers() {
   }

   public static List<String> all() {
      return TEMPLATES;
   }

   static {
      List<String> keys = new ArrayList<>();
      for (int i = 1; i <= COUNT; i++) {
         keys.add("cheaptrickaddon.whisper." + i);
      }
      TEMPLATES = Collections.unmodifiableList(keys);
   }
}
