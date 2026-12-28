package rotp.addons.anubis.world;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * What tells that a sword was here: a fine line slanting through a column that it cut without parting it, and, while the sword is
 * away, the print of its scabbard in the sand. Both are the game's own block displays pressed flat; all measures in blocks.
 */
final class RuinMarks {
    static final String LINE = "rotp_anubis.ruin_line";
    static final String PRINT = "rotp_anubis.ruin_print";
    private static final float SEEN_FROM_SHARE = 0.5F;

    /** The middle of the cut, in the column in the south-east. */
    private static final Vec3 LINE_MIDDLE = new Vec3(9, 2.35, 12);
    /** The display itself stands beside the column: inside of the stone it would have no light. */
    private static final Vec3 LINE_STANDS_AT = new Vec3(7.5, 2.35, 10.5);
    private static final float COLUMN_WIDTH = 2;
    private static final float PROUD_OF_THE_STONE = 0.008F;
    private static final float LINE_THICKNESS = 0.026F;
    private static final float LINE_RISES_TO_THE_EAST = 0.276F;
    private static final float LINE_RISES_TO_THE_SOUTH = -0.347F;

    /** The middle line of the scabbard as it lay there: long, and hardly bent. */
    private static final List<Vec3> PRINT_LINE = List.of(new Vec3(6.32, 0, 9.575), new Vec3(6.638, 0, 9.481), new Vec3(6.959, 0, 9.401),
            new Vec3(7.288, 0, 9.34), new Vec3(7.618, 0, 9.287));
    private static final double PRINT_WIDTH = 0.11;
    private static final float PRINT_THICKNESS = 0.01F;
    /** The pieces of the bent print run into each other by this much. */
    private static final double PRINT_OVERLAP = 0.02;
    /** The same sand as around, in the shade: nothing else has its colour. */
    private static final Brightness SHADE = new Brightness(0, 11);

    private RuinMarks() {}

    /**
     * Makes the ruin show what it should. Nothing when it does already.
     *
     * @param printed whether the print is to be seen
     */
    static void show(ServerLevel level, RuinSite site, boolean printed) {
        if (find(level, site, LINE, LINE_MIDDLE).isEmpty()) {
            add(level, site, LINE, Blocks.BLACK_TERRACOTTA.defaultBlockState(), LINE_STANDS_AT, cut(), null);
        }
        List<Display.BlockDisplay> print = find(level, site, PRINT, RuinSite.BLADE_END);
        if (!printed) {
            print.forEach(Display::discard);
        } else if (print.isEmpty()) {
            for (int i = 1; i < PRINT_LINE.size(); i++) {
                Vec3 from = PRINT_LINE.get(i - 1);
                Vec3 to = PRINT_LINE.get(i);
                add(level, site, PRINT, Blocks.SAND.defaultBlockState(), from.lerp(to, 0.5), strip(to.subtract(from)), SHADE);
            }
        }
    }

    static List<Display.BlockDisplay> find(ServerLevel level, RuinSite site, String mark, Vec3 around) {
        return level.getEntitiesOfClass(Display.BlockDisplay.class, AABB.ofSize(site.toWorld(around), 6, 6, 6),
                display -> display.getTags().contains(mark));
    }

    /** A thin slanting slice through the whole column, its rims a hair outside of the four sides. */
    private static Matrix4f cut() {
        float wide = COLUMN_WIDTH + 2 * PROUD_OF_THE_STONE;
        Vec3 middle = LINE_MIDDLE.subtract(LINE_STANDS_AT);
        return new Matrix4f(
                wide, LINE_RISES_TO_THE_EAST * wide, 0, 0,
                0, LINE_THICKNESS, 0, 0,
                0, LINE_RISES_TO_THE_SOUTH * wide, wide, 0,
                (float) middle.x - wide / 2,
                (float) middle.y - (LINE_RISES_TO_THE_EAST + LINE_RISES_TO_THE_SOUTH) * wide / 2 - LINE_THICKNESS / 2,
                (float) middle.z - wide / 2, 1);
    }

    private static Matrix4f strip(Vec3 along) {
        Vec3 length = along.add(along.normalize().scale(PRINT_OVERLAP));
        Vec3 width = new Vec3(-along.z, 0, along.x).normalize().scale(PRINT_WIDTH);
        Vec3 corner = length.add(width).scale(-0.5);
        return new Matrix4f(
                (float) length.x, 0, (float) length.z, 0,
                0, PRINT_THICKNESS, 0, 0,
                (float) width.x, 0, (float) width.z, 0,
                (float) corner.x, 0, (float) corner.z, 1);
    }

    private static void add(ServerLevel level, RuinSite site, String mark, BlockState block, Vec3 inRuin, Matrix4f shape,
            @Nullable Brightness light) {
        Display.BlockDisplay display = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level);
        CompoundTag tag = new CompoundTag();
        tag.put(Display.BlockDisplay.TAG_BLOCK_STATE, NbtUtils.writeBlockState(block));
        // As a matrix: the game's own form of a shape can only be written once it has been taken apart.
        tag.put(Display.TAG_TRANSFORMATION, ExtraCodecs.MATRIX4F.encodeStart(NbtOps.INSTANCE, shape).getOrThrow());
        tag.putFloat(Display.TAG_VIEW_RANGE, SEEN_FROM_SHARE);
        if (light != null) {
            tag.put(Display.TAG_BRIGHTNESS, Brightness.CODEC.encodeStart(NbtOps.INSTANCE, light).getOrThrow());
        }
        display.load(tag);
        display.addTag(mark);
        Vec3 at = site.toWorld(inRuin);
        display.moveTo(at.x, at.y, at.z, site.turnDegrees(), 0);
        level.addFreshEntity(display);
    }
}
