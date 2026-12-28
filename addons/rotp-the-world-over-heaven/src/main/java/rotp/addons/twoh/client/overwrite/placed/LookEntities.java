package rotp.addons.twoh.client.overwrite.placed;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/** What draws the rest of a look, as it draws a chest: block entities that stand nowhere in the world, know nothing and do nothing. */
public final class LookEntities {
    /** Every one that can still be drawn. */
    private static final Set<BlockEntity> PICTURES = Collections.newSetFromMap(new WeakHashMap<>());
    /** The one at each place. It stays as long as its look does: there are renderers that keep what they draw until it is removed. */
    private static final Map<BlockPos, BlockEntity> BY_PLACE = new HashMap<>();

    private LookEntities() {}

    /** Null if there is no more to this block than its model. */
    @Nullable
    static BlockEntity make(Level level, Part cell) {
        BlockState shown = cell.state();
        BlockEntity known = BY_PLACE.get(cell.pos());
        if (known != null && known.getBlockState() == shown) return known;
        remove(cell.pos());
        if (!(shown.getBlock() instanceof EntityBlock maker)) return null;
        return DrawnCells.ask(shown, null, () -> {
            BlockEntity picture = maker.newBlockEntity(cell.pos(), shown);
            if (picture != null) {
                picture.setLevel(level);
                PICTURES.add(picture);
                BY_PLACE.put(cell.pos(), picture);
            }
            return picture;
        });
    }

    /** The look in this cell is over or another one. */
    static void remove(BlockPos pos) {
        BlockEntity picture = BY_PLACE.remove(pos);
        if (picture == null) return;
        DrawnCells.ask(picture.getBlockState(), null, () -> {
            picture.setRemoved();
            return null;
        });
    }

    static void removeIn(ChunkPos chunk) {
        List.copyOf(BY_PLACE.keySet()).stream().filter(pos -> chunk.equals(new ChunkPos(pos))).forEach(LookEntities::remove);
    }

    /** The level itself is left. */
    static void forget() {
        BY_PLACE.clear();
    }

    public static boolean isPicture(BlockEntity entity) {
        return PICTURES.contains(entity);
    }

    /** @param draw is given a pose of its own: one that breaks off leaves it as it is then */
    public static void draw(BlockEntity picture, PoseStack pose, Consumer<PoseStack> draw) {
        PoseStack own = new PoseStack();
        own.last().pose().set(pose.last().pose());
        own.last().normal().set(pose.last().normal());
        DrawnCells.ask(picture.getBlockState(), null, () -> {
            draw.accept(own);
            return null;
        });
    }
}
