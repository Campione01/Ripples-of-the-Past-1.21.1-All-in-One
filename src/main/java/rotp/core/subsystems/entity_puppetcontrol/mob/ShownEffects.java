package rotp.core.subsystems.entity_puppetcontrol.mob;

import java.util.HashMap;
import java.util.Map;

import rotp.core.init.ModStatusEffects;

import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Mob;

/**
 * What the guide's client knows of the effects on the creature they steer: vanilla tells nobody but its riders, and that
 * client has to show them and to jump, fall and float by them. Server thread.
 */
final class ShownEffects {
	private static final int CLOCK_SLACK_TICKS = 2;

	private final Mob mob;
	private final ServerPlayer guide;
	private final Map<Holder<MobEffect>, Shown> shown = new HashMap<>();

	/** @param endTick by the creature's own clock, so that an effect that only runs down is no news */
	private record Shown(int amplifier, boolean ambient, boolean visible, long endTick) {

		static Shown of(MobEffectInstance effect, int clock) {
			return new Shown(effect.getAmplifier(), effect.isAmbient(), effect.isVisible(),
					effect.isInfiniteDuration() ? Long.MAX_VALUE : (long) clock + effect.getDuration());
		}

		boolean isNewsAfter(Shown last) {
			return amplifier != last.amplifier || ambient != last.ambient || visible != last.visible
					|| Math.abs(endTick - last.endTick) > CLOCK_SLACK_TICKS;
		}
	}

	ShownEffects(Mob mob, ServerPlayer guide) {
		this.mob = mob;
		this.guide = guide;
	}

	void tick() {
		Map<Holder<MobEffect>, MobEffectInstance> active = mob.getActiveEffectsMap();
		shown.keySet().removeIf(effect -> {
			boolean gone = !active.containsKey(effect);
			if (gone) {
				hide(effect);
			}
			return gone;
		});
		active.forEach((effect, instance) -> {
			Shown now = Shown.of(instance, mob.tickCount);
			Shown last = shown.get(effect);
			if (last == null || now.isNewsAfter(last)) {
				shown.put(effect, now);
				guide.connection.send(new ClientboundUpdateMobEffectPacket(mob.getId(), instance, false));
			}
		});
	}

	/** The guide's client has just met the creature again and knows nothing. */
	void forget() {
		shown.clear();
	}

	void end() {
		shown.keySet().forEach(this::hide);
		shown.clear();
	}

	private void hide(Holder<MobEffect> effect) {
		// some effects everybody around is told of, whoever steers it
		if (!ModStatusEffects.TRACKED_EFFECTS.contains(effect) || !mob.hasEffect(effect)) {
			guide.connection.send(new ClientboundRemoveMobEffectPacket(mob.getId(), effect));
		}
	}
}
