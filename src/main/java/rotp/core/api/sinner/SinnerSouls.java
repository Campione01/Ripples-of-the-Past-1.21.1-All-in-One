package rotp.core.api.sinner;

import java.util.HashMap;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import rotp.core.api.sinner.SinnerQuotas.Quotas;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record SinnerSouls(Map<String, Integer> kinds, int wildcard) {
	public static final SinnerSouls EMPTY = new SinnerSouls(Map.of(), 0);
	public static final Codec<SinnerSouls> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("kinds").forGetter(SinnerSouls::kinds),
			Codec.INT.fieldOf("wildcard").forGetter(SinnerSouls::wildcard)
	).apply(instance, SinnerSouls::decode));
	public static final StreamCodec<ByteBuf, SinnerSouls> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), SinnerSouls::kinds,
			ByteBufCodecs.VAR_INT, SinnerSouls::wildcard, SinnerSouls::decode);

	public SinnerSouls {
		kinds = Map.copyOf(kinds);
	}

	private static SinnerSouls decode(Map<String, Integer> kinds, int wildcard) {
		Quotas quotas = SinnerQuotas.current();
		Map<String, Integer> clamped = new HashMap<>();
		kinds.forEach((id, count) -> {
			int maximum = quotas.kind(id).map(SinnerQuotas.Kind::count).orElse(Integer.MAX_VALUE);
			clamped.put(id, Math.clamp(count, 0, maximum));
		});
		return new SinnerSouls(clamped, Math.clamp(wildcard, 0, quotas.total()));
	}
}
