package rotp.core.api.sinner;

import java.util.HashMap;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record SinnerSouls(Map<String, Integer> kinds, int wildcard) {
	public static final SinnerSouls EMPTY = new SinnerSouls(Map.of(), 0);
	public static final Codec<SinnerSouls> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("kinds").forGetter(SinnerSouls::kinds),
			Codec.INT.fieldOf("wildcard").forGetter(SinnerSouls::wildcard)
	).apply(instance, SinnerSouls::new));
	public static final StreamCodec<ByteBuf, SinnerSouls> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), SinnerSouls::kinds,
			ByteBufCodecs.VAR_INT, SinnerSouls::wildcard, SinnerSouls::new);

	public SinnerSouls {
		kinds = Map.copyOf(kinds);
	}
}
