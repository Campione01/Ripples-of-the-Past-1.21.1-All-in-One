package rotp.core.client.entityrender.stand;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import rotp.core.api.client.render.ClientRenderCompatibility;
import rotp.core.api.interplay.Element;
import rotp.core.api.interplay.Interplay;
import rotp.core.core.JojoMod;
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
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/**
 * Silver Chariot's burning rapier on this client (the flag StandEntity keeps for its 300 ticks): when it catches fire
 * (a whoosh and a burst of flame), while it burns (crackle, smoke, embers), and when it goes out, hissing in steam when
 * water or rain puts it out or dying down in smoke when it burns out. Every client that sees the Stand plays this from the
 * flag; the players in the interplay get its cue first ({@code flame_rapier}, {@code rapier_extinguish}), which plays it
 * at once, and the flag's change that follows is the same event, not a second one.
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = JojoMod.MOD_ID, value = Dist.CLIENT)
public final class RapierFire {
	public static final ResourceLocation FLAME_RAPIER = JojoMod.resLoc("flame_rapier");
	public static final ResourceLocation RAPIER_EXTINGUISH = JojoMod.resLoc("rapier_extinguish");
	static final ResourceLocation IGNITE_SOUND = JojoMod.resLoc("silver_chariot_rapier_ignite");
	static final ResourceLocation HISS_SOUND = JojoMod.resLoc("silver_chariot_rapier_hiss");
	/** A cue and the flag's change this close together are one event: the flag reaches the client right after the cue. */
	static final int SAME_EVENT_TICKS = 10;
	static final int RAMP_TICKS = 2;
	static final int FLARE_TICKS = 6;
	/** How much taller the flames leap as the blade catches. */
	static final float FLARE = 0.6F;
	static final int DIE_DOWN_TICKS = 12;
	static final int CRACKLE_ONE_IN = 18;
	/** A state no draw has collected from for this long is dropped, bursts and all. */
	static final int FORGET_TICKS = 40;
	static final int NEVER = Integer.MIN_VALUE / 2;

	private static final Int2ObjectOpenHashMap<State> STATES = new Int2ObjectOpenHashMap<>();
	private static final SoundEvent IGNITE = SoundEvent.createVariableRangeEvent(IGNITE_SOUND);
	private static final SoundEvent HISS = SoundEvent.createVariableRangeEvent(HISS_SOUND);
	private static int tick;
	private static boolean shaderPack;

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

		/** The flames' height over their steady height: a leap as the blade catches. */
		float flare(float time) {
			float since = time - litAt;
			return lit && since >= 0.0F && since < FLARE_TICKS ? 1.0F + FLARE * (1.0F - since / FLARE_TICKS) : 1.0F;
		}

		boolean pending() {
			return burst || steam || smoke;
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
		shaderPack = ClientRenderCompatibility.snapshot().irisShaderPackInUse();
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
			sound = IGNITE;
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
			// lit since the last tick: its start (and its leap) is the next tick's; one that came into view lit burns
			return onFire && stand.tickCount <= 1 ? 1.0F : 0.0F;
		}
		return state.strength(tick + partialTick);
	}

	static float flare(StandEntity stand, float partialTick) {
		State state = STATES.get(stand.getId());
		return state != null ? state.flare(tick + partialTick) : 1.0F;
	}

	static boolean pending(StandEntity stand) {
		State state = STATES.get(stand.getId());
		return state != null && state.pending();
	}

	/** Under an Iris shader pack the flames are Minecraft's fire sprites; read once a tick. */
	static boolean shaderPack() {
		return shaderPack;
	}

	/**
	 * Once a tick however often the blade is drawn: the bursts waiting since the fire caught or went out, and the burning
	 * blade's smoke and embers. {@code points} holds {@code count} points along the blade in world space.
	 */
	static void emit(StandEntity stand, float[] points, int count, float scale, boolean sprites) {
		State state = STATES.get(stand.getId());
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (state == null || state.emittedAt == tick || level == null || minecraft.isPaused() || count <= 0) {
			return;
		}
		state.emittedAt = tick;
		RandomSource random = level.random;
		if (state.burst) {
			state.burst = false;
			spray(level, random, points, count, ParticleTypes.FLAME, 12, 0.05F * scale, 0.04F, 0.03F);
			spray(level, random, points, count, ParticleTypes.LAVA, 2, 0.0F, 0.0F, 0.0F);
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
		if (state.lit) {
			if (random.nextFloat() < 0.35F) {
				spray(level, random, points, count, ParticleTypes.SMOKE, 1, 0.25F * scale, 0.005F, 0.03F);
			}
			if (random.nextFloat() < 0.2F) {
				spray(level, random, points, count, ParticleTypes.SMALL_FLAME, 1, 0.12F * scale, 0.01F, 0.04F);
			}
			if (sprites && random.nextFloat() < 0.6F) {
				spray(level, random, points, count, ParticleTypes.FLAME, 1, 0.03F * scale, 0.005F, 0.015F);
			}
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
