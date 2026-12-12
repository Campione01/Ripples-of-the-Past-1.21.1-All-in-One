package rotp.addons.stand_bearing_creatures.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The "empty" template is a single block, and the GameTest framework loads and
 * ticks only the chunks of a template's bounding box before a test runs. A
 * fixture standing in the next chunk may not tick, nor be found by its id, so
 * a test whose fixtures must keeps them in the template's chunk.
 * <p>
 * Kept in its chunk, a layout wider than the six blocks between templates
 * crosses its neighbors' places: the barriers the framework encases each
 * template in, which stay after their test (up to six blocks above a
 * template's position, over the four-block mob_skill_fixture), and the
 * layouts of the tests of the same batch whose templates share the chunk,
 * which run at the same time. So every layout stands above the highest of
 * those barriers, and each template of a chunk gets its own height.
 */
public final class TemplateChunkLayout {
    /** Fixtures laid two blocks up stand at seven, a block clear of the highest barrier roof. */
    private static final double LIFT = 5.0D;
    /** The height between the layouts of templates in one chunk, more than any range a fixture reacts within. */
    private static final double BAND = 16.0D;
    /** Templates stand six or more blocks apart, so no two in a chunk share a band. */
    private static final int TEMPLATE_PITCH = 6;
    private static final int BANDS_PER_ROW = 3;

    private TemplateChunkLayout() {}

    /**
     * The absolute position of a template-relative point of a layout whose
     * fixtures, their Stands included, stay within the given relative x and z
     * bounds, the whole layout moved by as few whole blocks as keep it inside
     * the template's chunk, and raised to the template's own height.
     */
    public static Vec3 absolute(GameTestHelper helper, Vec3 relative,
            double minX, double maxX, double minZ, double maxZ) {
        BlockPos template = helper.absolutePos(BlockPos.ZERO);
        return helper.absoluteVec(relative).add(
                shift(template.getX(), minX, maxX),
                LIFT + BAND * band(template),
                shift(template.getZ(), minZ, maxZ));
    }

    private static int band(BlockPos template) {
        return SectionPos.sectionRelative(template.getX()) / TEMPLATE_PITCH
                + BANDS_PER_ROW * (SectionPos.sectionRelative(template.getZ()) / TEMPLATE_PITCH);
    }

    private static int shift(int template, double min, double max) {
        int chunkStart = SectionPos.sectionToBlockCoord(
                SectionPos.blockToSectionCoord(template));
        int lowest = Mth.ceil(chunkStart - template - min);
        int highest = Mth.floor(
                chunkStart + SectionPos.SECTION_SIZE - template - max);
        return Mth.clamp(0, lowest, highest);
    }
}
