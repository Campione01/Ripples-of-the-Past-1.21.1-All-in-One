package rotp.addons.oasis.ground;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.entity.OasisControllerEntity;

/** The square of soft ground a wearer has opened. It stays where it was opened. Server only, and never saved. */
public final class Domain {
    /** Its columns of land are asked for a few at a time. */
    private static final int ASKED_PER_TICK = 8;
    private static final double SKIN = 1.0E-3;

    private final OasisControllerEntity stand;
    private final LivingEntity wearer;
    private final ServerLevel level;
    private final BlockPos middle;
    private final HardLand land = new HardLand();

    Domain(OasisControllerEntity stand, LivingEntity wearer, BlockPos middle) {
        this.stand = stand;
        this.wearer = wearer;
        this.level = (ServerLevel) wearer.level();
        this.middle = middle.immutable();
        ask(Integer.MAX_VALUE);
    }

    /** Where a domain opened by this wearer now would have its {@link #middle()}; null where he stands on nothing that softens. */
    @Nullable
    public static BlockPos middleUnder(LivingEntity wearer) {
        // In the ground he has none under him.
        if (Sunken.find(wearer) instanceof Sunken own && own.isInside()) {
            return null;
        }
        double surface = SoftGround.surface(wearer.level(), wearer.getBoundingBox(), OasisSpec.SINK_MAX_BLOCKS, HardLand.NONE);
        return Double.isNaN(surface) ? null : BlockPos.containing(wearer.getX(), Mth.ceil(surface - SKIN), wearer.getZ());
    }

    private void ask(int atMost) {
        if (wearer instanceof ServerPlayer player) {
            land.ask(player, middle, OasisSpec.DOMAIN_SIDE_BLOCKS / 2 / HardLand.CELL_BLOCKS, atMost);
        }
    }

    /** Every tick: asks again for the land whose answer has grown old. */
    public void askAgain() {
        ask(ASKED_PER_TICK);
    }

    public OasisControllerEntity stand() {
        return stand;
    }

    public LivingEntity wearer() {
        return wearer;
    }

    public ServerLevel level() {
        return level;
    }

    /** The cell above the ground its wearer stood on. What is at this height or above it is no ground but stands on it. */
    public BlockPos middle() {
        return middle;
    }

    /** The first of its columns; the last is {@link OasisSpec#DOMAIN_SIDE_BLOCKS} - 1 further, both ways. */
    public int minX() {
        return middle.getX() - OasisSpec.DOMAIN_SIDE_BLOCKS / 2;
    }

    public int minZ() {
        return middle.getZ() - OasisSpec.DOMAIN_SIDE_BLOCKS / 2;
    }

    /** Where feet have to be for the ground in it to take them. */
    AABB box() {
        return new AABB(minX(), middle.getY() - OasisSpec.DOMAIN_DOWN_BLOCKS, minZ(), minX() + OasisSpec.DOMAIN_SIDE_BLOCKS,
                middle.getY() + OasisSpec.DOMAIN_UP_BLOCKS, minZ() + OasisSpec.DOMAIN_SIDE_BLOCKS);
    }

    /** Whether this place is in the square, on whatever height. */
    boolean isOver(Vec3 place, double slackBlocks) {
        return place.x >= minX() - slackBlocks && place.x < minX() + OasisSpec.DOMAIN_SIDE_BLOCKS + slackBlocks
                && place.z >= minZ() - slackBlocks && place.z < minZ() + OasisSpec.DOMAIN_SIDE_BLOCKS + slackBlocks;
    }

    /** The land in it that its wearer may not change. It is asked for anew all the time. */
    public HardLand land() {
        return land;
    }
}
