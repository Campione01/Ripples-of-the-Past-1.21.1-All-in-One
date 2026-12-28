package rotp.addons.twoh.selfoverwrite;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Where The World Over Heaven stands to strike its own user. A clip strikes one point before the Stand, and the Stand keeps
 * its distance to the front of the user's box, so one reach fits every width; the height is made up by where it stands.
 */
public final class SelfOverwritePlacement {
    /** From the front of the user's box to the middle of the Stand. */
    public static final double GAP_BLOCKS = 1.0;
    /**
     * Where the fist comes to rest in the level and in the downward clip, from the middle between the Stand's feet. The
     * level one goes on into the box: a body that stands upright is slimmer than that.
     */
    public static final double LEVEL_FIST_FORWARD_BLOCKS = 1.13;
    public static final double LEVEL_FIST_HEIGHT_BLOCKS = 0.967;
    public static final double DOWN_FIST_FORWARD_BLOCKS = 0.953;
    public static final double DOWN_FIST_HEIGHT_BLOCKS = 0.414;
    /** Users lower than this are struck downwards. */
    public static final double DOWN_BELOW_BLOCKS = 1.3;

    private SelfOverwritePlacement() {}

    /**
     * @param feet the middle between the Stand's feet
     * @param yRot degrees: the Stand looks at its user
     * @param down the downward clip
     */
    public record Place(Vec3 feet, float yRot, boolean down) {
        /** Where the fist comes to rest. */
        public Vec3 fist() {
            return ahead(down ? DOWN_FIST_FORWARD_BLOCKS : LEVEL_FIST_FORWARD_BLOCKS);
        }

        /** Where it meets the front of the user's box: the place for the light of the blow. */
        public Vec3 struck() {
            return ahead(GAP_BLOCKS);
        }

        private Vec3 ahead(double blocks) {
            return feet.add(Vec3.directionFromRotation(0.0F, yRot).scale(blocks)).add(0.0, fistHeight(down), 0.0);
        }
    }

    /** The fist lands on a user of this height at all; one who is lower still is shown the light alone. */
    public static boolean reaches(double userHeight) {
        return userHeight >= DOWN_FIST_HEIGHT_BLOCKS;
    }

    /** A user of this height is struck with the downward clip. */
    public static boolean strikesDown(double userHeight) {
        return userHeight < DOWN_BELOW_BLOCKS;
    }

    /**
     * Before a user of this size: {@code userWidth} / 2 + {@link #GAP_BLOCKS} ahead of where they look, on their ground, or
     * floating when the middle of their body is higher than the fist reaches.
     *
     * @param userYRot degrees, where the user looks
     */
    public static Place before(Vec3 userFeet, float userYRot, double userWidth, double userHeight) {
        boolean down = strikesDown(userHeight);
        double lift = Math.max(0.0, userHeight / 2.0 - fistHeight(down));
        Vec3 feet = userFeet.add(Vec3.directionFromRotation(0.0F, userYRot).scale(userWidth / 2.0 + GAP_BLOCKS))
                .add(0.0, lift, 0.0);
        return new Place(feet, Mth.wrapDegrees(userYRot + 180.0F), down);
    }

    private static double fistHeight(boolean down) {
        return down ? DOWN_FIST_HEIGHT_BLOCKS : LEVEL_FIST_HEIGHT_BLOCKS;
    }
}
