package rotp.core.client.interplay;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import rotp.core.api.interplay.Element;
import rotp.core.core.JojoMod;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * What an interplay cue looks and sounds like at its subject: a few bursts of Minecraft's own pixel particles and one
 * sound, one look per element (cohesion review A.5: every interplay is seen and heard). Ids, not registry objects, so the
 * table loads without the game; {@link InterplayCueRenderer} resolves them when a cue plays.
 */
@OnlyIn(Dist.CLIENT)
public record CueLook(String name, List<Burst> bursts, ResourceLocation sound, float volume, float pitch) {
	public enum Motion {
		/** Out from the subject in every direction. */
		OUT,
		/** Up from around the subject. */
		UP,
		/** Around the subject in a flat ring, sliding along it. */
		RING,
		/** Down from above the subject. */
		FALL
	}

	public record Burst(ResourceLocation particle, int count, float spread, float speed, Motion motion) {}

	public static final CueLook FIRE = look("fire", "item.firecharge.use", 0.7F, 1.0F,
			burst("flame", 14, 0.5F, 0.06F, Motion.OUT),
			burst("lava", 3, 0.3F, 0.0F, Motion.UP));
	public static final CueLook COLD = look("cold", "block.powder_snow.break", 1.0F, 1.3F,
			burst("snowflake", 16, 0.6F, 0.05F, Motion.OUT),
			burst("item_snowball", 6, 0.5F, 0.1F, Motion.FALL));
	public static final CueLook WATER = look("water", "entity.generic.splash", 0.6F, 1.1F,
			burst("splash", 20, 0.6F, 0.0F, Motion.OUT),
			burst("falling_water", 8, 0.5F, 0.0F, Motion.FALL));
	public static final CueLook ELECTRIC = look("electric", "entity.lightning_bolt.impact", 0.3F, 1.8F,
			burst("electric_spark", 18, 0.6F, 0.25F, Motion.OUT));
	public static final CueLook LIGHT = look("light", "block.amethyst_block.chime", 1.0F, 1.2F,
			burst("end_rod", 12, 0.5F, 0.03F, Motion.OUT));
	public static final CueLook HAMON = new CueLook("hamon",
			List.of(new Burst(JojoMod.resLoc("hamon_spark"), 14, 0.5F, 0.08F, Motion.OUT)),
			JojoMod.resLoc("hamon_spark"), 0.8F, 1.0F);
	public static final CueLook SPIN = look("spin", "item.trident.riptide_1", 0.5F, 1.5F,
			burst("crit", 16, 0.6F, 0.12F, Motion.RING));
	public static final CueLook EXPLOSION = look("explosion", "entity.generic.explode", 0.3F, 1.6F,
			burst("poof", 12, 0.5F, 0.08F, Motion.OUT),
			burst("smoke", 8, 0.4F, 0.05F, Motion.UP));
	/** A cue with no element: a blow, a push, a counter. */
	public static final CueLook CONTACT = look("contact", "entity.player.attack.strong", 0.6F, 1.0F,
			burst("crit", 10, 0.4F, 0.15F, Motion.OUT));
	/** Fire put out by water. */
	public static final CueLook STEAM = look("steam", "entity.generic.extinguish_fire", 0.7F, 1.0F,
			burst("cloud", 10, 0.4F, 0.06F, Motion.UP),
			burst("white_smoke", 8, 0.4F, 0.04F, Motion.UP));

	private static final Map<Element, CueLook> BY_ELEMENT = byElement();

	public CueLook {
		bursts = List.copyOf(bursts);
	}

	/** {@code element} null: {@link #CONTACT}. */
	public static CueLook of(@Nullable Element element) {
		return element != null ? BY_ELEMENT.get(element) : CONTACT;
	}

	private static Map<Element, CueLook> byElement() {
		Map<Element, CueLook> looks = new EnumMap<>(Element.class);
		looks.put(Element.FIRE, FIRE);
		looks.put(Element.COLD, COLD);
		looks.put(Element.WATER, WATER);
		looks.put(Element.ELECTRIC, ELECTRIC);
		looks.put(Element.LIGHT, LIGHT);
		looks.put(Element.HAMON, HAMON);
		looks.put(Element.SPIN, SPIN);
		looks.put(Element.EXPLOSION, EXPLOSION);
		return looks;
	}

	private static CueLook look(String name, String vanillaSound, float volume, float pitch, Burst... bursts) {
		return new CueLook(name, List.of(bursts), ResourceLocation.withDefaultNamespace(vanillaSound), volume, pitch);
	}

	private static Burst burst(String vanillaParticle, int count, float spread, float speed, Motion motion) {
		return new Burst(ResourceLocation.withDefaultNamespace(vanillaParticle), count, spread, speed, motion);
	}
}
