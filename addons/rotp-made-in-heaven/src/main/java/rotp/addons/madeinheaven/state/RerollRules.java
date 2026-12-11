package rotp.addons.madeinheaven.state;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Small differences in nature (DESIGN E.3, DECISIONS rounds 3 and 5), the rules alone: which mob of the old universe
 * the new one draws again, and from what. A re-roll is lawful: it draws only what that mob could have been born with
 * in vanilla 1.21.1, with vanilla's weights, so a blue axolotl, a killer rabbit or a dyed sheep never comes out of it
 * (and is never re-rolled itself). A picked mob takes another look than its own (reroll.share is the share of animals
 * that change): it draws again until the look differs, which keeps vanilla's weights among the other looks. A hash of
 * the mob's UUID and the epoch decides both whether it is picked and what it becomes, so the answer is the same at the
 * cut and at a later load. Looks are named by the vanilla enum constants NatureRerollService resolves. Pure, for the
 * contract.
 */
public final class RerollRules {
    public static final double DEFAULT_SHARE = 0.25D;
    /** Draws a picked mob gets to come out different; only a look with no lawful other (a gold rabbit) runs out. */
    static final int MAX_DRAWS = 64;

    public static final List<String> HORSE_COATS =
            List.of("WHITE", "CREAMY", "CHESTNUT", "BROWN", "BLACK", "GRAY", "DARK_BROWN");
    public static final List<String> HORSE_MARKINGS =
            List.of("NONE", "WHITE", "WHITE_FIELD", "WHITE_DOTS", "BLACK_DOTS");
    public static final List<String> LLAMA_COATS = List.of("CREAMY", "WHITE", "BROWN", "GRAY");
    public static final List<String> PARROT_COATS = List.of("RED_BLUE", "BLUE", "GREEN", "YELLOW_BLUE", "GRAY");
    /** Axolotl.Variant's common ones; blue is the rare, bred-only colour. */
    public static final List<String> AXOLOTL_COMMON = List.of("LUCY", "WILD", "GOLD", "CYAN");
    /** The colours a sheep can be born with (Sheep.getRandomSheepColor); any other one was dyed. */
    public static final List<String> SHEEP_NATURAL = List.of("WHITE", "BLACK", "GRAY", "LIGHT_GRAY", "BROWN", "PINK");
    /** Rabbit.Variant's natural colours by biome; EVIL (the killer rabbit) is never born. */
    public static final List<String> RABBIT_NATURAL =
            List.of("BROWN", "WHITE", "BLACK", "WHITE_SPLOTCHED", "GOLD", "SALT");
    /** TropicalFish.Pattern and DyeColor have 12 and 16 values, drawn by index in vanilla's order. */
    public static final int TROPICAL_PATTERNS = 12;
    public static final int DYE_COLORS = 16;
    public static final int TROPICAL_COMMON_VARIANTS = 22;

    public enum Kind {
        CAT,
        HORSE,
        LLAMA,
        PARROT,
        RABBIT,
        AXOLOTL,
        SHEEP,
        PANDA,
        TROPICAL_FISH
    }

    /** Rabbit's biome rule: BiomeTags.SPAWNS_WHITE_RABBITS, SPAWNS_GOLD_RABBITS, or neither. */
    public enum RabbitBiome {
        WHITE,
        GOLD,
        OTHER
    }

    /** What keeps a mob as it is (DESIGN E.3 "Never changed"), as NatureRerollService reads it off the mob. */
    public record Guard(
            boolean rerollable,
            boolean neverReroll,
            boolean tame,
            boolean named,
            boolean leashed,
            boolean persistent,
            boolean fromBucket,
            boolean riding) {
        public boolean allows() {
            return rerollable && !neverReroll && !tame && !named && !leashed && !persistent && !fromBucket && !riding;
        }
    }

    /**
     * A re-roll's result. {@code first} and {@code second}: the coat and markings (horse), the main and hidden gene
     * (panda), else the look alone. {@code index}: the cat's place in its sorted default_spawns, or the tropical
     * fish's common variant. {@code pattern}, {@code base}, {@code patternColour}: a tropical fish outside the common
     * variants, by index in vanilla's order. Unused numbers are -1.
     */
    public record Look(String first, String second, int index, int pattern, int base, int patternColour) {
        public static Look of(String look) {
            return new Look(look, null, -1, -1, -1, -1);
        }

        public static Look of(String first, String second) {
            return new Look(first, second, -1, -1, -1, -1);
        }

        public static Look at(int index) {
            return new Look(null, null, index, -1, -1, -1);
        }

        /**
         * Whether this drawn look is the mob's own. A mob's own tropical fish look carries its pattern and colours and
         * the place of its common variant (-1 for none), so a drawn common variant and a drawn pattern compare alike.
         */
        public boolean sameAs(Look own) {
            if (index >= 0) {
                return index == own.index;
            }
            if (pattern >= 0) {
                return pattern == own.pattern && base == own.base && patternColour == own.patternColour;
            }
            return Objects.equals(first, own.first) && Objects.equals(second, own.second);
        }
    }

    private RerollRules() {}

    public static long seed(UUID entity, int epoch) {
        long seed = mix(entity.getMostSignificantBits() ^ 0x6D696873746174L);
        seed = mix(seed ^ entity.getLeastSignificantBits());
        return mix(seed ^ (long) epoch * 0x9E3779B97F4A7C15L);
    }

    /** The mob's first draw against the share: picked or not. */
    public static boolean picked(long seed, double share) {
        return share > 0.0D && new Draws(seed).nextDouble() < share;
    }

    /**
     * The new look of a picked mob, never its own. {@code own} is its look now, as NatureRerollService reads it (null
     * when unknown: then nothing is left out, and the cases below that need it stay as they are), {@code catVariants}
     * the size of the cat's default_spawns, and the result null when the mob stays as it is: a blue axolotl, a killer
     * rabbit, a dyed sheep, or a look with no lawful other.
     */
    public static Look draw(Kind kind, long seed, Look own, RabbitBiome biome, int catVariants) {
        String current = own == null ? null : own.first();
        boolean kept = switch (kind) {
            case CAT -> catVariants <= 0;
            case RABBIT -> "EVIL".equals(current);
            case AXOLOTL -> !AXOLOTL_COMMON.contains(current);
            case SHEEP -> !SHEEP_NATURAL.contains(current);
            default -> false;
        };
        if (kept) {
            return null;
        }
        Draws draws = new Draws(seed);
        draws.nextDouble(); // the pick
        for (int i = 0; i < MAX_DRAWS; i++) {
            Look look = once(kind, draws, biome, catVariants);
            if (own == null || !look.sameAs(own)) {
                return look;
            }
        }
        return null;
    }

    private static Look once(Kind kind, Draws draws, RabbitBiome biome, int catVariants) {
        return switch (kind) {
            case CAT -> Look.at(draws.nextInt(catVariants));
            case HORSE -> Look.of(pick(HORSE_COATS, draws), pick(HORSE_MARKINGS, draws));
            case LLAMA -> Look.of(pick(LLAMA_COATS, draws));
            case PARROT -> Look.of(pick(PARROT_COATS, draws));
            case RABBIT -> Look.of(rabbit(biome, draws));
            case AXOLOTL -> Look.of(pick(AXOLOTL_COMMON, draws));
            case SHEEP -> Look.of(sheep(draws));
            case PANDA -> Look.of(pandaGene(draws), pandaGene(draws));
            case TROPICAL_FISH -> tropicalFish(draws);
        };
    }

    /** Rabbit.getRandomRabbitVariant. */
    static String rabbit(RabbitBiome biome, Draws draws) {
        int roll = draws.nextInt(100);
        return switch (biome) {
            case WHITE -> roll < 80 ? "WHITE" : "WHITE_SPLOTCHED";
            case GOLD -> "GOLD";
            case OTHER -> roll < 50 ? "BROWN" : roll < 90 ? "SALT" : "BLACK";
        };
    }

    /** Sheep.getRandomSheepColor. */
    static String sheep(Draws draws) {
        int roll = draws.nextInt(100);
        if (roll < 5) {
            return "BLACK";
        }
        if (roll < 10) {
            return "GRAY";
        }
        if (roll < 15) {
            return "LIGHT_GRAY";
        }
        if (roll < 18) {
            return "BROWN";
        }
        return draws.nextInt(500) == 0 ? "PINK" : "WHITE";
    }

    /** Panda.Gene.getRandom. */
    static String pandaGene(Draws draws) {
        int roll = draws.nextInt(16);
        if (roll == 0) {
            return "LAZY";
        }
        if (roll == 1) {
            return "WORRIED";
        }
        if (roll == 2) {
            return "PLAYFUL";
        }
        if (roll == 4) {
            return "AGGRESSIVE";
        }
        if (roll < 9) {
            return "WEAK";
        }
        return roll < 11 ? "BROWN" : "NORMAL";
    }

    /** TropicalFish.finalizeSpawn: nine in ten a common variant, else any pattern in any two colours. */
    static Look tropicalFish(Draws draws) {
        if (draws.nextDouble() < 0.9D) {
            return Look.at(draws.nextInt(TROPICAL_COMMON_VARIANTS));
        }
        int pattern = draws.nextInt(TROPICAL_PATTERNS);
        int base = draws.nextInt(DYE_COLORS);
        int patternColour = draws.nextInt(DYE_COLORS);
        return new Look(null, null, -1, pattern, base, patternColour);
    }

    private static String pick(List<String> values, Draws draws) {
        return values.get(draws.nextInt(values.size()));
    }

    private static long mix(long value) {
        long z = value + 0x9E3779B97F4A7C15L;
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return z ^ z >>> 31;
    }

    /** A splitmix64 stream from one seed: the same draws for the same mob and epoch, anywhere. */
    static final class Draws {
        private long state;

        Draws(long seed) {
            state = seed;
        }

        long nextLong() {
            state += 0x9E3779B97F4A7C15L;
            long z = state;
            z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
            z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
            return z ^ z >>> 31;
        }

        double nextDouble() {
            return (nextLong() >>> 11) * 0x1.0p-53;
        }

        int nextInt(int bound) {
            return (int) Math.floorMod(nextLong(), (long) bound);
        }
    }
}
