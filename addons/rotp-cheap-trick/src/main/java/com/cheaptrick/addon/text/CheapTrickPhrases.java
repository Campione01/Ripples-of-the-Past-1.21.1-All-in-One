package com.cheaptrick.addon.text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** The donor's phrase pools as lang keys; the text of every language lives in assets/cheaptrickaddon/lang. */
public final class CheapTrickPhrases {
   private static final String PREFIX = "cheaptrickaddon.phrase.";
   private static final String[] MANIPULATION = keys("manipulation", 23);
   private static final String[] FALSE_CARE = keys("false_care", 17);
   private static final String[] PROVOCATION = keys("provocation", 16);
   private static final String[] REQUESTS = keys("requests", 14);
   private static final String[] MOCKERY = keys("mockery", 13);
   private static final String[] THREATS = keys("threats", 13);
   private static final String[] FAKE_REMORSE = keys("fake_remorse", 12);
   private static final String[] GENERAL_ACTIVITY = keys("general_activity", 16);
   private static final String[] NIGHT = keys("night", 6);
   private static final String[] RAIN = keys("rain", 5);
   private static final String[] CAVE = keys("cave", 7);
   private static final String[] ALONE = keys("alone", 6);
   private static final String[] OTHERS_NEAR = keys("others_near", 6);
   private static final String[] COMBAT = keys("combat", 6);
   private static final String[] WATER = keys("water", 4);
   private static final String[] TRAVEL = keys("travel", 5);
   private static final String[] LOW_HEALTH = keys("low_health", 4);
   private static final Map<CheapTrickPhrases.Context, List<String>> BY_CONTEXT = new EnumMap<>(CheapTrickPhrases.Context.class);

   private CheapTrickPhrases() {
   }

   private static String[] keys(String group, int count) {
      String[] keys = new String[count];
      for (int i = 0; i < count; i++) {
         keys[i] = PREFIX + group + "." + (i + 1);
      }
      return keys;
   }

   private static List<String> listOf(String[] arr) {
      List<String> l = new ArrayList<>();
      Collections.addAll(l, arr);
      return l;
   }

   public static List<String> get(CheapTrickPhrases.Context context) {
      return BY_CONTEXT.get(context);
   }

   public static List<String> all() {
      List<String> all = new ArrayList<>();

      for (CheapTrickPhrases.Context c : CheapTrickPhrases.Context.values()) {
         all.addAll(BY_CONTEXT.get(c));
      }

      return all;
   }

   static {
      List<String> generic = new ArrayList<>();
      Collections.addAll(generic, MANIPULATION);
      Collections.addAll(generic, FALSE_CARE);
      Collections.addAll(generic, PROVOCATION);
      Collections.addAll(generic, REQUESTS);
      Collections.addAll(generic, MOCKERY);
      Collections.addAll(generic, THREATS);
      Collections.addAll(generic, FAKE_REMORSE);
      Collections.addAll(generic, GENERAL_ACTIVITY);
      BY_CONTEXT.put(CheapTrickPhrases.Context.GENERIC, Collections.unmodifiableList(generic));
      BY_CONTEXT.put(CheapTrickPhrases.Context.NIGHT, Collections.unmodifiableList(listOf(NIGHT)));
      BY_CONTEXT.put(CheapTrickPhrases.Context.RAIN, Collections.unmodifiableList(listOf(RAIN)));
      BY_CONTEXT.put(CheapTrickPhrases.Context.CAVE, Collections.unmodifiableList(listOf(CAVE)));
      BY_CONTEXT.put(CheapTrickPhrases.Context.ALONE, Collections.unmodifiableList(listOf(ALONE)));
      BY_CONTEXT.put(CheapTrickPhrases.Context.OTHERS_NEAR, Collections.unmodifiableList(listOf(OTHERS_NEAR)));
      BY_CONTEXT.put(CheapTrickPhrases.Context.COMBAT, Collections.unmodifiableList(listOf(COMBAT)));
      BY_CONTEXT.put(CheapTrickPhrases.Context.WATER, Collections.unmodifiableList(listOf(WATER)));
      BY_CONTEXT.put(CheapTrickPhrases.Context.TRAVEL, Collections.unmodifiableList(listOf(TRAVEL)));
      BY_CONTEXT.put(CheapTrickPhrases.Context.LOW_HEALTH, Collections.unmodifiableList(listOf(LOW_HEALTH)));
   }

   public static enum Context {
      GENERIC,
      NIGHT,
      RAIN,
      CAVE,
      ALONE,
      OTHERS_NEAR,
      COMBAT,
      WATER,
      TRAVEL,
      LOW_HEALTH;
   }
}
