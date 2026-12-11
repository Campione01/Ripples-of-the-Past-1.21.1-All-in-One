package rotp.addons.scarymonsters.tool;

import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;

public record DinosaurizedTool(UUID id, UUID owner, long since, int kills, Optional<Integer> ownMaxDamage) {
    public static final Codec<DinosaurizedTool> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(DinosaurizedTool::id),
            UUIDUtil.CODEC.fieldOf("owner").forGetter(DinosaurizedTool::owner),
            Codec.LONG.fieldOf("since").forGetter(DinosaurizedTool::since),
            ExtraCodecs.NON_NEGATIVE_INT.fieldOf("kills").forGetter(DinosaurizedTool::kills),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("own_max_damage").forGetter(DinosaurizedTool::ownMaxDamage)
    ).apply(instance, DinosaurizedTool::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, DinosaurizedTool> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, DinosaurizedTool::id,
            UUIDUtil.STREAM_CODEC, DinosaurizedTool::owner,
            ByteBufCodecs.VAR_LONG, DinosaurizedTool::since,
            ByteBufCodecs.VAR_INT, DinosaurizedTool::kills,
            ByteBufCodecs.optional(ByteBufCodecs.VAR_INT), DinosaurizedTool::ownMaxDamage,
            DinosaurizedTool::new);
}
