package rotp.addons.twoh.overwrite.conversion.body;

import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;

/**
 * What a being is while it walks about as a block. It lies on the being itself and is sent to everybody who sees it. How long it
 * lasts is said by the record of the overwrite.
 *
 * @param block   the block whose nature, picture and touch it has; while it is settled the one the world has
 * @param patch   a small portal instead of a single block of it
 * @param settled the cell of the world in which it stands as a real block, of a door the lower one and of a bed the foot; null
 *                while it walks. Not saved with the being: the record of the overwrite knows it
 */
public record WalkingForm(BlockState block, boolean patch, @Nullable BlockPos settled) {
    static final Codec<WalkingForm> CODEC = RecordCodecBuilder.create(form -> form.group(
            BlockState.CODEC.fieldOf("block").forGetter(WalkingForm::block),
            Codec.BOOL.fieldOf("patch").forGetter(WalkingForm::patch)).apply(form, WalkingForm::new));
    static final StreamCodec<ByteBuf, WalkingForm> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.idMapper(Block.BLOCK_STATE_REGISTRY), WalkingForm::block,
            ByteBufCodecs.BOOL, WalkingForm::patch,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC), form -> Optional.ofNullable(form.settled),
            (block, patch, settled) -> new WalkingForm(block, patch, settled.orElse(null)));

    /** One that walks. */
    public WalkingForm(BlockState block, boolean patch) {
        this(block, patch, null);
    }

    /** Whether it takes others along instead of being a body they touch: it keeps the being's own size then. */
    public boolean isPortal() {
        return PortalForm.Kind.of(block.getBlock()) != null;
    }

    /** Whether both are the same block, however that stands, how far it has grown and whether it is settled. */
    public boolean isLike(@Nullable WalkingForm other) {
        return other != null && block.is(other.block.getBlock()) && patch == other.patch;
    }

    /** All cells of the world its block stands in, that of {@link #settled} first; none while it walks. */
    public List<BlockPos> cells() {
        return settled == null ? List.of() : WholeBlock.parts(settled, block).stream().map(Part::pos).toList();
    }
}
