package rotp.core.api.stand;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/**
 * How a Stand fights with a weapon in its hand: which hand strikes each kind of blow, how that hand sounds, and which clips
 * show it. {@link StandWeaponProfiles} gives one to an item or a stack; both sides read it from the Stand's synced hand.
 * Reach, damage and speed stay with the Stand's attributes.
 *
 * <p>With a clip variant {@code v} the clip {@code v_c} plays in place of {@code c}. It is looked for in the Stand's skin,
 * then in its default skin, then in the weapon's own set for this Stand, then in the weapon's set for all Stands. In each,
 * a Silver Chariot without rapier or armor asks for {@code v_no_rapier_c} and {@code v_no_armor_c} first, and a blow for the
 * clip of the arm that strikes: {@code v_c_right} or {@code v_c_left}, before {@code v_c} for either arm. A combo's number
 * comes last ({@code v_punch_right2}). A move the Stand has a clip of its own for needs the variant of that very name.
 * Clips are made for a weapon in the right hand; for one in the left hand they play mirrored. Without a variant the Stand's
 * usual clip plays, mirrored if the other arm has to strike.</p>
 *
 * @param light rule of the light blows, not null
 * @param heavy rule of the heavy blows, not null
 * @param barrage rule of the barrage, not null
 * @param clipVariant prefix of the weapon's clips without the underscore after it (lower case letters, digits, underscores),
 *        empty for the usual clips
 * @param animations the weapon's own animation set, empty for none: {@code ns:path} reads
 *        {@code assets/ns/animations/path.animation.json} for all Stands and
 *        {@code assets/ns/animations/path/<Stand's namespace>/<Stand's path>.animation.json} for one Stand
 */
public record StandWeaponProfile(BlowRule light, BlowRule heavy, BlowRule barrage,
		Optional<String> clipVariant, Optional<ResourceLocation> animations) {
	private static final Pattern VARIANT = Pattern.compile("[a-z0-9_]*[a-z0-9]");

	public static final Codec<StandWeaponProfile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BlowRule.CODEC.optionalFieldOf("light", BlowRule.USUAL).forGetter(StandWeaponProfile::light),
			BlowRule.CODEC.optionalFieldOf("heavy", BlowRule.USUAL).forGetter(StandWeaponProfile::heavy),
			BlowRule.CODEC.optionalFieldOf("barrage", BlowRule.USUAL).forGetter(StandWeaponProfile::barrage),
			Codec.STRING.validate(StandWeaponProfile::checkVariant).optionalFieldOf("clip_variant").forGetter(StandWeaponProfile::clipVariant),
			ResourceLocation.CODEC.optionalFieldOf("animations").forGetter(StandWeaponProfile::animations))
			.apply(instance, StandWeaponProfile::new));

	public StandWeaponProfile {
		Objects.requireNonNull(light, "light");
		Objects.requireNonNull(heavy, "heavy");
		Objects.requireNonNull(barrage, "barrage");
		Objects.requireNonNull(clipVariant, "clipVariant");
		Objects.requireNonNull(animations, "animations");
		clipVariant.ifPresent(variant -> checkVariant(variant).getOrThrow(IllegalArgumentException::new));
	}

	/** @return the rule of this kind of blow, never null */
	public BlowRule blow(StandBlow blow) {
		return switch (blow) {
			case LIGHT -> light;
			case HEAVY -> heavy;
			case BARRAGE -> barrage;
		};
	}

	private static DataResult<String> checkVariant(String variant) {
		return VARIANT.matcher(variant).matches() ? DataResult.success(variant) : DataResult.error(() -> "Clip variant '"
				+ variant + "' may only have lower case letters, digits and underscores, and no underscore at its end");
	}

	/** A profile to register in code ({@link StandWeaponProfiles#register}). What is not set stays as with empty hands. */
	public static Builder builder() {
		return new Builder();
	}

	/**
	 * One kind of blow.
	 *
	 * @param hand which hand strikes, not null
	 * @param swingSound sound of the weapon's hand as it swings, played by the clients that hear the Stand; empty for the
	 *        blow's usual one
	 * @param hitSound sound of the weapon's hand as it hits, played by the server; empty for the blow's usual one. Both play
	 *        with the volume and pitch of the sound they replace, and a Stand skin can replace them as any sound of a Stand
	 */
	public record BlowRule(StandWeaponHand hand, Optional<Holder<SoundEvent>> swingSound, Optional<Holder<SoundEvent>> hitSound) {
		public static final BlowRule USUAL = new BlowRule(StandWeaponHand.USUAL, Optional.empty(), Optional.empty());

		public static final Codec<BlowRule> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				StandWeaponHand.CODEC.optionalFieldOf("hand", StandWeaponHand.USUAL).forGetter(BlowRule::hand),
				SoundEvent.CODEC.optionalFieldOf("swing_sound").forGetter(BlowRule::swingSound),
				SoundEvent.CODEC.optionalFieldOf("hit_sound").forGetter(BlowRule::hitSound))
				.apply(instance, BlowRule::new));

		public BlowRule {
			Objects.requireNonNull(hand, "hand");
			Objects.requireNonNull(swingSound, "swingSound");
			Objects.requireNonNull(hitSound, "hitSound");
		}
	}

	public static final class Builder {
		private final Map<StandBlow, BlowRule> blows = new EnumMap<>(StandBlow.class);
		@Nullable private String clipVariant;
		@Nullable private ResourceLocation animations;

		private Builder() {}

		public Builder blow(StandBlow blow, StandWeaponHand hand) {
			return blow(blow, hand, null, null);
		}

		/** @param swingSound null for the blow's usual one, likewise hitSound */
		public Builder blow(StandBlow blow, StandWeaponHand hand,
				@Nullable Holder<SoundEvent> swingSound, @Nullable Holder<SoundEvent> hitSound) {
			blows.put(blow, new BlowRule(hand, Optional.ofNullable(swingSound), Optional.ofNullable(hitSound)));
			return this;
		}

		public Builder clipVariant(String clipVariant) {
			this.clipVariant = clipVariant;
			return this;
		}

		public Builder animations(ResourceLocation animations) {
			this.animations = animations;
			return this;
		}

		public StandWeaponProfile build() {
			return new StandWeaponProfile(rule(StandBlow.LIGHT), rule(StandBlow.HEAVY), rule(StandBlow.BARRAGE),
					Optional.ofNullable(clipVariant), Optional.ofNullable(animations));
		}

		private BlowRule rule(StandBlow blow) {
			return blows.getOrDefault(blow, BlowRule.USUAL);
		}
	}
}
