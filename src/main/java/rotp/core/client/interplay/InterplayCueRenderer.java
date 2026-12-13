package rotp.core.client.interplay;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.api.client.interplay.InterplayCueLooks;
import rotp.core.api.interplay.InterplayCue;
import rotp.core.api.interplay.InterplayCuePayload;
import rotp.core.client.entityrender.stand.RapierFire;
import rotp.core.client.ui.hud_misc.BottomLeftNotifications;
import rotp.core.core.JojoMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * An interplay cue as the players in it see it (cohesion review A.5): its element's particles and sound at the subject,
 * and the first time a player meets the rule, a line in the bottom-left notices. Silver Chariot's rapier catching fire and
 * going out play as the blade itself (RapierFire).
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class InterplayCueRenderer {
	static final String NOTICE = "jojo_ripples.interplay.notice";
	static final String FOUND = "jojo_ripples.interplay.found";
	private static final double[] PLACE = new double[6];

	private InterplayCueRenderer() {}

	@SubscribeEvent
	public static void onCue(InterplayCue event) {
		play(event.payload());
	}

	static void play(InterplayCuePayload cue) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return;
		}
		if (cue.firstTime()) {
			BottomLeftNotifications.add(notice(cue.ruleId(), I18n::exists));
		}
		Entity subject = level.getEntity(cue.entityId());
		if (RapierFire.onCue(cue.ruleId(), subject)) {
			return;
		}
		show(level, CueLook.of(InterplayCueLooks.elementOf(cue.ruleId())), subject, cue.pos());
	}

	/**
	 * The rule's own notice ({@code interplay.<namespace>.<path>.notice}), or its name, after "Interplay:"; with neither,
	 * that an interplay was found.
	 */
	static Component notice(ResourceLocation rule, Predicate<String> translated) {
		String notice = rule.toLanguageKey("interplay", "notice");
		if (translated.test(notice)) {
			return Component.translatable(NOTICE, Component.translatable(notice));
		}
		String name = rule.toLanguageKey("interplay", "name");
		if (translated.test(name)) {
			return Component.translatable(NOTICE, Component.translatable(name));
		}
		return Component.translatable(FOUND);
	}

	static void show(ClientLevel level, CueLook look, @Nullable Entity subject, BlockPos pos) {
		double x = subject != null ? subject.getX() : pos.getX() + 0.5;
		double y = subject != null ? subject.getY() : pos.getY();
		double z = subject != null ? subject.getZ() : pos.getZ() + 0.5;
		float width = subject != null ? Math.max(subject.getBbWidth(), 0.4F) : 1.0F;
		float height = subject != null ? Math.max(subject.getBbHeight(), 0.4F) : 1.0F;
		RandomSource random = level.random;
		for (CueLook.Burst burst : look.bursts()) {
			ParticleOptions particle = particle(burst.particle());
			if (particle == null) {
				continue;
			}
			for (int i = 0; i < burst.count(); i++) {
				place(burst, width, height, random.nextFloat(), random.nextFloat(), random.nextFloat(), PLACE);
				level.addParticle(particle, x + PLACE[0], y + PLACE[1], z + PLACE[2], PLACE[3], PLACE[4], PLACE[5]);
			}
		}
		level.playLocalSound(x, y + height * 0.5, z, SoundEvent.createVariableRangeEvent(look.sound()),
				SoundSource.PLAYERS, look.volume(), look.pitch() * (0.95F + random.nextFloat() * 0.1F), false);
	}

	/**
	 * Where one particle of a burst starts, from the subject's feet, and how it moves: {@code out} offset x, y, z, then
	 * speed x, y, z. {@code a}, {@code b} and {@code c} are its random draws, each 0 to 1.
	 */
	static void place(CueLook.Burst burst, float width, float height, float a, float b, float c, double[] out) {
		double spread = burst.spread() * Math.max(width, 1.0F);
		double angle = a * Mth.TWO_PI;
		double cos = Math.cos(angle);
		double sin = Math.sin(angle);
		double middle = height * 0.5;
		switch (burst.motion()) {
		case OUT -> {
			// a point on the sphere round the subject's middle, moving away from it
			double up = b * 2.0 - 1.0;
			double across = Math.sqrt(1.0 - up * up);
			double dx = across * cos;
			double dz = across * sin;
			double reach = spread * (0.35 + 0.65 * c);
			set(out, dx * reach, middle + up * reach, dz * reach,
					dx * burst.speed(), up * burst.speed(), dz * burst.speed());
		}
		case UP -> {
			double reach = spread * Math.sqrt(b);
			set(out, cos * reach, c * height * 0.8, sin * reach, 0.0, burst.speed() * (0.6 + 0.4 * c), 0.0);
		}
		case RING -> set(out, cos * spread, middle + (b - 0.5) * height * 0.3, sin * spread,
				-sin * burst.speed(), 0.0, cos * burst.speed());
		case FALL -> {
			double reach = spread * Math.sqrt(b);
			set(out, cos * reach, height + 0.2 + c * 0.3, sin * reach, 0.0, -burst.speed(), 0.0);
		}
		}
	}

	private static void set(double[] out, double x, double y, double z, double speedX, double speedY, double speedZ) {
		out[0] = x;
		out[1] = y;
		out[2] = z;
		out[3] = speedX;
		out[4] = speedY;
		out[5] = speedZ;
	}

	@Nullable
	private static ParticleOptions particle(ResourceLocation id) {
		ParticleType<?> type = BuiltInRegistries.PARTICLE_TYPE.get(id);
		return type instanceof SimpleParticleType simple ? simple : null;
	}
}
