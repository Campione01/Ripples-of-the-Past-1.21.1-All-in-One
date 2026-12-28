package rotp.core.client.entityrender.stand;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.core.JojoMod;
import rotp.core.init.ModParticles;
import rotp.core.init.ModSoundEvents;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.JojoModUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Silver Chariot's burning rapier on this client (the flag StandEntity keeps for its 300 ticks): when it catches fire
 * (Magician's Red's fire sound and a flash of its flames), while it burns (crackle, smoke), and when it goes out, hissing
 * in steam when water or rain puts it out or dying down in smoke when it burns out. Every client that sees the Stand
 * plays this from the flag; the players in the interplay get its cue first ({@code flame_rapier},
 * {@code rapier_extinguish}), which plays it at once, and the flag's change that follows is the same event, not a second
 * one.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class RapierFire {
	public static final ResourceLocation FLAME_RAPIER = JojoMod.resLoc("flame_rapier");
	public static final ResourceLocation RAPIER_EXTINGUISH = JojoMod.resLoc("rapier_extinguish");
	static final ResourceLocation HISS_SOUND = JojoMod.resLoc("silver_chariot_rapier_hiss");
	/** A cue and the flag's change this close together are one event: the flag reaches the client right after the cue. */
	static final int SAME_EVENT_TICKS = 10;
	static final int RAMP_TICKS = 2;
	/** How long Magician's Red's flames flash round the blade as it catches. */
	static final int FLASH_TICKS = 6;
	static final int FLASH_FLAMES = 5;
	static final int DIE_DOWN_TICKS = 12;
	static final int CRACKLE_ONE_IN = 18;
	/** A state no draw has collected from for this long is dropped, bursts and all. */
	static final int FORGET_TICKS = 40;
	static final int NEVER = Integer.MIN_VALUE / 2;
	/** Where smoke and flashes come from: points along the blade, in the rapier's pixels, from the guard to the tip. */
	static final int POINTS = 7;
	static final float BLADE_FROM = -2.5F;
	static final float BLADE_TO = -18.5F;
	static final float BLADE_BLOCKS = (BLADE_FROM - BLADE_TO) / 16.0F;

	private static final Int2ObjectOpenHashMap<State> STATES = new Int2ObjectOpenHashMap<>();
	private static final SoundEvent HISS = SoundEvent.createVariableRangeEvent(HISS_SOUND);
	private static final Vector3f SCRATCH = new Vector3f();
	private static int tick;
	private static boolean levelPass;

	private RapierFire() {}

	enum Event {
		NONE, IGNITE, DOUSE, BURN_OUT
	}

	/** What this client knows of one Stand's blade fire. */
	static final class State {
		boolean lit;
		int litAt = NEVER;
		int outAt = NEVER;
		int cueLitAt = NEVER;
		int cueOutAt = NEVER;
		boolean doused;
		int emittedAt = NEVER;
		boolean burst;
		boolean steam;
		boolean smoke;

		/** The flag as a tick sees it. A flag older than a cue that just came is left for its update. */
		Event observe(boolean onFire, boolean wet, int now) {
			if (onFire == lit) {
				return Event.NONE;
			}
			if (onFire ? now - cueOutAt <= SAME_EVENT_TICKS : now - cueLitAt <= SAME_EVENT_TICKS) {
				return Event.NONE;
			}
			lit = onFire;
			if (onFire) {
				litAt = now;
				doused = false;
				burst = true;
				return Event.IGNITE;
			}
			outAt = now;
			doused = wet;
			if (wet) {
				steam = true;
				return Event.DOUSE;
			}
			smoke = true;
			return Event.BURN_OUT;
		}

		Event cue(boolean ignite, int now) {
			if (ignite) {
				cueLitAt = now;
				if (lit) {
					return Event.NONE;
				}
				lit = true;
				litAt = now;
				doused = false;
				burst = true;
				return Event.IGNITE;
			}
			cueOutAt = now;
			if (!lit) {
				// the flag came first and was taken for burning out (water this client cannot see): it was water
				if (doused || now - outAt > SAME_EVENT_TICKS) {
					return Event.NONE;
				}
				doused = true;
				smoke = false;
				steam = true;
				return Event.DOUSE;
			}
			lit = false;
			outAt = now;
			doused = true;
			steam = true;
			return Event.DOUSE;
		}

		/** 0 to 1: how much flame the blade shows at this moment, partial ticks in. */
		float strength(float time) {
			if (lit) {
				return Mth.clamp((time - litAt) / RAMP_TICKS, 0.0F, 1.0F);
			}
			if (doused || outAt == NEVER) {
				return 0.0F;
			}
			return Mth.clamp(1.0F - (time - outAt) / DIE_DOWN_TICKS, 0.0F, 1.0F);
		}

		boolean flashing(int now) {
			return lit && now - litAt < FLASH_TICKS;
		}

		boolean pending() {
			return burst || steam || smoke;
		}

		/**
		 * Drops a flash or a puff no draw collected within FORGET_TICKS of its event, as finished() drops an unlit state: a
		 * burning blade is never finished, and one first drawn long after it caught or went out would show that moment late.
		 */
		void expire(int now) {
			if (burst && now - litAt > FORGET_TICKS) {
				burst = false;
			}
			if ((steam || smoke) && now - Math.max(outAt, cueOutAt) > FORGET_TICKS) {
				steam = false;
				smoke = false;
			}
		}

		boolean finished(int now) {
			return !lit && now - Math.max(outAt, cueOutAt) > (pending() ? FORGET_TICKS : DIE_DOWN_TICKS + 2);
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		if (!Minecraft.getInstance().isPaused()) {
			tick++;
		}
	}

	@SubscribeEvent
	public static void onRenderStage(RenderLevelStageEvent event) {
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
			levelPass = true;
		}
		else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
			levelPass = false;
		}
	}

	/** True while the world is drawn: a pose then has the camera at the origin, axes as the world's. */
	static boolean inWorldPass() {
		return levelPass;
	}

	/**
	 * The points along the blade into {@code out} from {@code offset}, as the pose places them. Returns the blade's scale,
	 * its length over the model's.
	 */
	static float bladePoints(Matrix4f pose, float[] out, int offset) {
		for (int i = 0; i < POINTS; i++) {
			float z = Mth.lerp(i / (float) (POINTS - 1), BLADE_FROM, BLADE_TO) / 16.0F;
			pose.transformPosition(0.0F, 0.0F, z, SCRATCH);
			out[offset + i * 3] = SCRATCH.x;
			out[offset + i * 3 + 1] = SCRATCH.y;
			out[offset + i * 3 + 2] = SCRATCH.z;
		}
		int last = offset + (POINTS - 1) * 3;
		float dx = out[last] - out[offset];
		float dy = out[last + 1] - out[offset + 1];
		float dz = out[last + 2] - out[offset + 2];
		return Mth.sqrt(dx * dx + dy * dy + dz * dz) / BLADE_BLOCKS;
	}

	@SubscribeEvent
	public static void onEntityTick(EntityTickEvent.Post event) {
		if (!(event.getEntity() instanceof StandEntity stand) || !stand.level().isClientSide()) {
			return;
		}
		boolean onFire = stand.isSilverChariotRapierOnFire();
		State state = STATES.get(stand.getId());
		if (state == null) {
			if (!onFire) {
				return;
			}
			state = new State();
			// a Stand that comes into view already burning makes no sound
			state.lit = stand.tickCount <= 1;
			STATES.put(stand.getId(), state);
		}
		Event happened = state.observe(onFire, wet(stand), tick);
		boolean visible = visible(stand);
		if (visible) {
			play(stand, happened);
			if (state.lit && stand.getRandom().nextInt(CRACKLE_ONE_IN) == 0) {
				stand.level().playLocalSound(stand.getX(), stand.getY() + stand.getBbHeight() * 0.6, stand.getZ(),
						SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.35F, 0.9F + stand.getRandom().nextFloat() * 0.3F,
						false);
			}
		}
		state.expire(tick);
		if (state.finished(tick)) {
			STATES.remove(stand.getId());
		}
	}

	/** A cue for the rapier: played here, not as an element's look. False: not a rapier cue. */
	public static boolean onCue(ResourceLocation rule, Entity subject) {
		boolean ignite = FLAME_RAPIER.equals(rule);
		if (!ignite && !RAPIER_EXTINGUISH.equals(rule)) {
			return false;
		}
		if (subject instanceof StandEntity stand) {
			State state = STATES.get(stand.getId());
			if (state == null) {
				state = new State();
				state.lit = stand.isSilverChariotRapierOnFire();
				STATES.put(stand.getId(), state);
			}
			if (visible(stand)) {
				play(stand, state.cue(ignite, tick));
			}
			else {
				state.cue(ignite, tick);
			}
		}
		return true;
	}

	private static void play(StandEntity stand, Event happened) {
		SoundEvent sound;
		float volume;
		float pitch;
		switch (happened) {
		case IGNITE -> {
			sound = ModSoundEvents.MAGICIANS_RED_FIRE_BLAST.get();
			volume = 0.8F;
			pitch = 1.0F;
		}
		case DOUSE -> {
			sound = HISS;
			volume = 0.7F;
			pitch = 1.0F;
		}
		default -> {
			return;
		}
		}
		stand.level().playLocalSound(stand.getX(), stand.getY() + stand.getBbHeight() * 0.6, stand.getZ(), sound,
				SoundSource.PLAYERS, volume, pitch * (0.92F + stand.getRandom().nextFloat() * 0.16F), false);
	}

	/** Water or rain on the Stand as this client sees it, rain fields it was sent included. */
	static boolean wet(StandEntity stand) {
		return stand.isInWaterOrRain() || stand.level().getFluidState(stand.blockPosition()).is(FluidTags.WATER)
				|| Interplay.fieldAt(stand.level(), stand.blockPosition(), Element.WATER);
	}

	static boolean visible(StandEntity stand) {
		Player player = Minecraft.getInstance().player;
		return player != null && (!stand.isInvisibleTo(player)
				|| stand.underInvisibilityEffect() && JojoModUtil.seesInvisibleAsSpectator(player));
	}

	/** 0 to 1 for the blade of this Stand, its flag as drawn now. */
	static float strength(StandEntity stand, boolean onFire, float partialTick) {
		State state = STATES.get(stand.getId());
		if (state == null) {
			// lit since the last tick: its start is the next tick's; one that came into view lit burns
			return onFire && stand.tickCount <= 1 ? 1.0F : 0.0F;
		}
		return state.strength(tick + partialTick);
	}

	static boolean pending(StandEntity stand) {
		State state = STATES.get(stand.getId());
		return state != null && state.pending();
	}

	/**
	 * Once a tick however often the blade is drawn: Magician's Red's flames flashing as the fire catches, the steam or
	 * smoke as it goes out, and the burning blade's smoke. {@code points} holds {@code count} points along the blade in
	 * world space.
	 */
	static void emit(StandEntity stand, float[] points, int count, float scale) {
		State state = STATES.get(stand.getId());
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (state == null || state.emittedAt == tick || level == null || minecraft.isPaused() || count <= 0) {
			return;
		}
		state.emittedAt = tick;
		RandomSource random = level.random;
		if (state.burst || state.flashing(tick)) {
			state.burst = false;
			// MR's own one-tick flame, the particle its flame streams are drawn with
			for (int i = 0; i < FLASH_FLAMES; i++) {
				int at = random.nextInt(count) * 3;
				level.addParticle(ModParticles.FLAME_ONE_TICK.get(),
						points[at] + (random.nextFloat() - 0.5F) * 0.16F * scale,
						points[at + 1] + (random.nextFloat() - 0.5F) * 0.16F * scale,
						points[at + 2] + (random.nextFloat() - 0.5F) * 0.16F * scale, 0.0D, 0.0D, 0.0D);
			}
		}
		if (state.steam) {
			state.steam = false;
			spray(level, random, points, count, ParticleTypes.CLOUD, 10, 0.05F * scale, 0.03F, 0.06F);
			spray(level, random, points, count, ParticleTypes.WHITE_SMOKE, 8, 0.05F * scale, 0.02F, 0.04F);
		}
		if (state.smoke) {
			state.smoke = false;
			spray(level, random, points, count, ParticleTypes.SMOKE, 8, 0.05F * scale, 0.01F, 0.03F);
		}
		if (state.lit && random.nextFloat() < 0.35F) {
			spray(level, random, points, count, ParticleTypes.SMOKE, 1, 0.25F * scale, 0.005F, 0.03F);
		}
	}

	private static void spray(ClientLevel level, RandomSource random, float[] points, int count, ParticleOptions particle,
			int amount, float rise, float sideways, float up) {
		for (int i = 0; i < amount; i++) {
			int at = random.nextInt(count) * 3;
			level.addParticle(particle, points[at], points[at + 1] + rise, points[at + 2],
					(random.nextFloat() - 0.5F) * 2.0F * sideways, up * (0.5F + random.nextFloat()),
					(random.nextFloat() - 0.5F) * 2.0F * sideways);
		}
	}

	@SubscribeEvent
	public static void onLeave(EntityLeaveLevelEvent event) {
		if (event.getLevel().isClientSide() && event.getEntity() instanceof StandEntity) {
			STATES.remove(event.getEntity().getId());
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			forget();
		}
	}

	@SubscribeEvent
	public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
		forget();
	}

	static void forget() {
		STATES.clear();
		STATES.trim();
	}

	static int trackedForTest() {
		return STATES.size();
	}

	static void trackForTest(int entityId) {
		STATES.put(entityId, new State());
	}
}
