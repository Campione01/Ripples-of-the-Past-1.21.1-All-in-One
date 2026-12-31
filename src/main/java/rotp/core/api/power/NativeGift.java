package rotp.core.api.power;

import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForgeMod;

/**
 * What a power, a Stand, a form or a carried thing can give its own holder for as long as it is theirs ({@link NativeGifts}).
 * A level is as strong as that level of the effect the gift is named after, 1 being the effect's level I; the numbers are
 * the effect's own.
 */
public enum NativeGift {
	/** Health Boost. The only one whose modifier is saved: the game cuts the health to the most there is as it loads. */
	HEALTH(MobEffects.HEALTH_BOOST),
	STRENGTH(MobEffects.DAMAGE_BOOST),
	SPEED(MobEffects.MOVEMENT_SPEED),
	/** Attack speed and digging. */
	HASTE(MobEffects.DIG_SPEED) {
		@Override
		void modifiers(int level, BiConsumer<Holder<Attribute>, AttributeModifier> output) {
			super.modifiers(level, output);
			// Player.getDigSpeed
			output.accept(Attributes.BLOCK_BREAK_SPEED, modifier(0.2F * level, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	},
	JUMP(MobEffects.JUMP) {
		@Override
		void modifiers(int level, BiConsumer<Holder<Attribute>, AttributeModifier> output) {
			super.modifiers(level, output);
			// LivingEntity.getJumpBoostPower
			output.accept(Attributes.JUMP_STRENGTH, modifier(0.1F * level, AttributeModifier.Operation.ADD_VALUE));
		}
	},
	/** Dolphin's Grace, which is the same at every level: the top speed it gives while sprint swimming. */
	SWIMMING(null) {
		@Override
		void modifiers(int level, BiConsumer<Holder<Attribute>, AttributeModifier> output) {
			output.accept(NeoForgeMod.SWIM_SPEED, modifier(1.5D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	},
	/** Regeneration, by heal(): whatever holds healing back or takes a price for it does so here too. */
	HEALING(null),
	/** Resistance. Beside a potion of it the stronger of the two counts alone, never their sum. */
	RESISTANCE(null),
	/** Fire Resistance, the same at every level. */
	FIRE_PROOF(null),
	/** Night Vision, the same at every level, unless the player has turned it off ({@link NightVisionAbility}). */
	NIGHT_VISION(null),
	/** The holder's own blows hurt Stands (ModStatusEffects.INTEGRATED_STAND), the same at every level. */
	INTEGRATED_STAND(null);

	@Nullable private final Holder<MobEffect> effect;
	private final ResourceLocation modifierId = JojoMod.resLoc("native_" + name().toLowerCase(java.util.Locale.ROOT));

	NativeGift(@Nullable Holder<MobEffect> effect) {
		this.effect = effect;
	}

	/** The modifiers a level of 1 or more puts on its holder; none for a gift that no attribute can carry. */
	void modifiers(int level, BiConsumer<Holder<Attribute>, AttributeModifier> output) {
		if (effect != null) {
			effect.value().createModifiers(level - 1, (attribute, modifier) ->
					output.accept(attribute, modifier(modifier.amount(), modifier.operation())));
		}
	}

	AttributeModifier modifier(double amount, AttributeModifier.Operation operation) {
		return new AttributeModifier(modifierId, amount, operation);
	}
}
