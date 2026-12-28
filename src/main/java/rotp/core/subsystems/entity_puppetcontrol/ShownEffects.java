package rotp.core.subsystems.entity_puppetcontrol;

import java.util.HashMap;
import java.util.Map;

import rotp.core.init.ModStatusEffects;

import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/**
 * What the guide's client knows of the effects on the body they steer: vanilla tells nobody but its riders, and that client
 * has to show them and, where it simulates the body, to jump, fall and float by them. Server thread.
 */
public final class ShownEffects {
	private static final int CLOCK_SLACK_TICKS = 2;

	private final LivingEntity body;
	private final ServerPlayer guide;
	private final Map<Holder<MobEffect>, Shown> shown = new HashMap<>();

	/** @param endTick by the body's own clock, so that an effect that only runs down is no news */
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

	public ShownEffects(LivingEntity body, ServerPlayer guide) {
		this.body = body;
		this.guide = guide;
	}

	public void tick() {
		Map<Holder<MobEffect>, MobEffectInstance> active = body.getActiveEffectsMap();
		shown.keySet().removeIf(effect -> {
			boolean gone = !active.containsKey(effect);
			if (gone) {
				hide(effect);
			}
			return gone;
		});
		active.forEach((effect, instance) -> {
			Shown now = Shown.of(instance, body.tickCount);
			Shown last = shown.get(effect);
			if (last == null || now.isNewsAfter(last)) {
				shown.put(effect, now);
				guide.connection.send(new ClientboundUpdateMobEffectPacket(body.getId(), instance, false));
			}
		});
	}

	/** The guide's client has just met the body again and knows nothing. */
	public void forget() {
		shown.clear();
	}

	public void end() {
		shown.keySet().forEach(this::hide);
		shown.clear();
	}

	private void hide(Holder<MobEffect> effect) {
		// some effects everybody around is told of, whoever steers it
		if (!ModStatusEffects.TRACKED_EFFECTS.contains(effect) || !body.hasEffect(effect)) {
			guide.connection.send(new ClientboundRemoveMobEffectPacket(body.getId(), effect));
		}
	}
}
