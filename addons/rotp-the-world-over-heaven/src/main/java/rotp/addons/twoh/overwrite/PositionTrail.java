package rotp.addons.twoh.overwrite;

import java.util.Optional;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What the kept places say about how a being came to where it is. */
public final class PositionTrail {
    private static final double LEVEL_BLOCKS = 0.01;
    /** At the top of a leap one step is level too. */
    private static final int STANDING_STEPS = 2;

    private PositionTrail() {}

    /** Where a being stood before the fall that ends now, and before the leap that led to it; empty when that is not kept. */
    public static Optional<Vec3> stoodBeforeFall(LivingEntity being) {
        long now = being.getServer().overworld().getGameTime();
        double ground = being.getY();
        Vec3 later = being.position();
        boolean inLeap = false;
        int levelSteps = 0;
        for (int age = 1; age <= PositionHistory.MAX_AGE; age++) {
            var frame = PositionHistory.at(being, now - age);
            if (frame == null) break;
            Vec3 earlier = frame.position();
            double higher = earlier.y - later.y;
            boolean level = Math.abs(higher) <= LEVEL_BLOCKS;
            boolean above = later.y > ground + LEVEL_BLOCKS;
            levelSteps = level ? levelSteps + 1 : 0;
            if ((above || inLeap) && levelSteps == STANDING_STEPS) return Optional.of(earlier);
            if (inLeap && higher > LEVEL_BLOCKS) return Optional.of(later);
            if (above && higher < -LEVEL_BLOCKS) inLeap = true;
            later = earlier;
        }
        return later.y > ground + LEVEL_BLOCKS ? Optional.of(later) : Optional.empty();
    }
}
