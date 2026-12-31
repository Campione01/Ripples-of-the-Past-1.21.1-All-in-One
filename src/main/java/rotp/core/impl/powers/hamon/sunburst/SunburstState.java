package rotp.core.impl.powers.hamon.sunburst;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import rotp.core.api.hamon.UndeadHamonBurn.Limb;
import rotp.core.api.stand.StandUserSize;
import rotp.core.customobjects.explosion.CustomExplosion;
import rotp.core.entityattachment.SynchronizablePlayerData;
import rotp.core.entityattachment.TickingEntityData;
import rotp.core.impl.powers.hamon.HamonBlastExplosion;
import rotp.core.impl.powers.hamon.HamonData;
import rotp.core.impl.powers.hamon.abilities.HamonAbilityHelpers;
import rotp.core.impl.powers.vampirism.VampirismData;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.playerpower.PlayerPower;
import rotp.core.util.functions.DamageUtil;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * How far a body is burnt open from within by its own Hamon. Breathing opens it, letting go runs it back, and a move lets it
 * flash; once it is open altogether, or burnt to nothing, it is locked, bursts, and is dead at the end. The server decides;
 * whoever sees the body is told of every turn and counts the ticks between them by itself, whoever comes later is told how
 * things stand. A body whose time stands still keeps its state. Not saved: whoever comes back to the world is whole, only a
 * locked body does not get away by leaving it (SunburstEvents).
 */
public final class SunburstState implements TickingEntityData, SynchronizablePlayerData {
	/** From open altogether back to whole. */
	public static final int RUN_BACK_TICKS = 35;
	public static final int LOCKED_TICKS = 18;
	/** The Hamon wave goes out with the flash. */
	public static final int WAVE_TICK = 2;
	public static final int BEAT_TICKS = 10;
	public static final int FLASH_TICKS = 11;
	/** So long after a burn of its own an undead body does not heal, as after the sun's. */
	public static final int HEALING_REST_TICKS = 40;
	/** Breathing this far open gives the user Hamon Spread, as the held suicide move did after 30 of its 100 ticks. */
	private static final float SPREAD_OPENNESS = reached(0.3F);
	private static final int SPREAD_TICKS = 100;
	private static final int SPREAD_AMPLIFIER = 1;
	private static final int BREATH_BURN_PERIOD_TICKS = 5;
	private static final int NOT_LOCKED = -1;
	private static final float OPEN = reached(1.0F);
	private static final float WAVE_RADIUS_BLOCKS = 6.0F;

	/** What the openness does until the next turn. */
	public enum Course {
		WHOLE, OPENING, CLOSING, LOCKED, GONE
	}

	/** An openness is a sum of many small steps, which may miss a round value by a hair. */
	private static float reached(float openness) {
		return openness - 1.0E-4F;
	}

	// server thread only: the bodies that are not whole, for whoever has to reach them all (a rewind)
	private static final Set<SunburstState> NOT_WHOLE = Collections.newSetFromMap(new WeakHashMap<>());

	private final LivingEntity entity;
	private Course course = Course.WHOLE;
	private float openness;
	private float opennessBefore;
	private float openingPerTick;
	private int lockedTicks = NOT_LOCKED;
	private int flashTicks = FLASH_TICKS;
	private float flashStrength;
	private Limb flashLimb = Limb.MAIN_ARM;

	private boolean ticking;
	private boolean breathed;
	private int breathStrengthLevel;
	private int breathTicks;
	private float owedLoss;
	private long lastBeatTime = Long.MIN_VALUE;
	private long healingRestsUntil = Long.MIN_VALUE;
	private boolean settling;

	public SunburstState(LivingEntity entity) {
		this.entity = entity;
		addTicking(entity);
		addSynchronization(entity);
	}

	public static SunburstState get(LivingEntity entity) {
		return entity.getData(ModDataAttachmentTypes.SUNBURST);
	}

	/** The state if the entity has ever had one; asking does not make one. */
	public static Optional<SunburstState> existing(LivingEntity entity) {
		return entity.getExistingData(ModDataAttachmentTypes.SUNBURST);
	}

	/** Server: every body that is burnt open now. */
	static void forEachNotWhole(Consumer<SunburstState> action) {
		Set.copyOf(NOT_WHOLE).forEach(action);
	}

	LivingEntity entity() {
		return entity;
	}

	public Course course() {
		return course;
	}

	/** 0 whole, 1 open altogether. */
	public float openness() {
		return openness;
	}

	public float openness(float partialTick) {
		return opennessBefore + (openness - opennessBefore) * partialTick;
	}

	/** Ticks since the body was locked, -1 when it is not. */
	public int lockedTicks() {
		return lockedTicks;
	}

	public boolean isLocked() {
		return course == Course.LOCKED;
	}

	/**
	 * Whether the entity's body is burnt open by breathing: from its first breath until it is whole again, or for good. No aura
	 * of ordinary Hamon lies over it then. Both sides.
	 */
	public static boolean isBurntOpen(LivingEntity entity) {
		return existing(entity).filter(state -> state.course != Course.WHOLE).isPresent();
	}

	/** Whether the entity's body has burst, alive in name until {@link #LOCKED_TICKS} or dead of it. Both sides. */
	public static boolean hasBurst(LivingEntity entity) {
		return existing(entity).filter(state -> state.isLocked() || state.course == Course.GONE).isPresent();
	}

	/** Ticks since the last move's flash began; from {@link #FLASH_TICKS} on it is over. */
	public int flashTicks() {
		return flashTicks;
	}

	/** 0 for a light move, 1 for a heavy one. */
	public float flashStrength() {
		return flashStrength;
	}

	public Limb flashLimb() {
		return flashLimb;
	}

	/** Server: the entity breathed Hamon in this tick, of at least this Strength level. */
	public void breathe(int leastStrengthLevel) {
		breathed = canBurn();
		if (breathed) {
			breathStrengthLevel = leastStrengthLevel;
		}
		// an entity ticks the data made during its tick only from the next one on, which would be a breath for nothing
		if (breathed && !ticking) {
			tick();
		}
	}

	/** Server: a single move came out. */
	public boolean burnByMove(float share, float strength, Limb limb) {
		if (!canBurn()) {
			return false;
		}
		flash(strength, limb);
		burn(share);
		return true;
	}

	/** Server: one beat of a move that goes on, or of a blow that carries Hamon; not more than one in {@link #BEAT_TICKS}. */
	public boolean burnByBeat(float share, Limb limb) {
		long time = entity.level().getGameTime();
		// a game time before the last beat is one that was set back
		if (!canBurn() || lastBeatTime != Long.MIN_VALUE && time >= lastBeatTime && time - lastBeatTime < BEAT_TICKS) {
			return false;
		}
		lastBeatTime = time;
		flash(0.0F, limb);
		burn(share);
		return true;
	}

	private boolean canBurn() {
		return !entity.level().isClientSide() && entity.isAlive() && course != Course.LOCKED && course != Course.GONE;
	}

	/** Server: whether the body's own healing rests after a burn. */
	public boolean healingRests() {
		return entity.level().getGameTime() < healingRestsUntil;
	}

	/** Whether damage that does not break every protection leaves the body alone: it has burst already. */
	public boolean refusesDamage() {
		return course == Course.LOCKED && !settling;
	}

	@Override
	public void tick() {
		ticking = true;
		opennessBefore = openness;
		if (entity.isRemoved() || isTimeStopped()) {
			return;
		}
		if (flashTicks < FLASH_TICKS) {
			flashTicks++;
		}
		if (entity.level().isClientSide()) {
			clientTick();
			return;
		}
		boolean breathing = breathed;
		breathed = false;
		if (!entity.isAlive()) {
			// something else killed it: a burst body stays burst, any other goes dark and lies there as the dead do
			if (course != Course.WHOLE && course != Course.GONE) {
				turn(course == Course.LOCKED ? Course.GONE : Course.WHOLE);
			}
			return;
		}
		switch (course) {
		case GONE -> clear();	// brought back to life where it lay
		case LOCKED -> tickLocked();
		default -> {
			SunburstBody body = breathing ? SunburstBody.of(entity) : null;
			if (body != null) {
				tickBreathing(body);
			}
			else if (openness > 0.0F) {
				tickClosing();
			}
		}
		}
	}

	/** Whether the body stands still in stopped time, and its state with it. Both sides. */
	public boolean isTimeStopped() {
		var timeStop = ModDataAttachmentTypes.TIME_STOP.get();
		return entity.level().hasData(timeStop) && entity.level().getData(timeStop).shouldFreeze(entity);
	}

	private void tickBreathing(SunburstBody body) {
		float before = openness;
		openingPerTick = 1.0F / body.breathTicks();
		openness = Math.min(openness + openingPerTick, 1.0F);
		owedLoss += body.breathLoss(openness) - body.breathLoss(before);
		breathTicks++;
		if (openness >= OPEN) {
			lock();
			return;
		}
		if (before < SPREAD_OPENNESS && openness >= SPREAD_OPENNESS) {
			// the icon alone: no swirls of a potion round a body that burns like this
			entity.addEffect(new MobEffectInstance(ModStatusEffects.HAMON_SPREAD, SPREAD_TICKS, SPREAD_AMPLIFIER, false, false, true));
		}
		if (course != Course.OPENING) {
			turn(Course.OPENING);
		}
		if (breathTicks % BREATH_BURN_PERIOD_TICKS == 0) {
			payOwedLoss();
		}
	}

	private void tickClosing() {
		breathTicks = 0;
		payOwedLoss();
		if (course == Course.LOCKED) {
			return;
		}
		openness = Math.max(openness - 1.0F / RUN_BACK_TICKS, 0.0F);
		Course next = openness > 0.0F ? Course.CLOSING : Course.WHOLE;
		if (course != next) {
			turn(next);
		}
	}

	private void payOwedLoss() {
		float share = owedLoss;
		owedLoss = 0.0F;
		if (share > 0.0F) {
			burn(share);
		}
	}

	/**
	 * Takes a share of the maximum health, past armour, effects, the scarf and the user's own Hamon strength: it burns
	 * inside. Not by hurt(), whose red tint, tilt and interruption belong to blows. The last health is not taken here: the
	 * body bursts instead.
	 */
	private void burn(float share) {
		healingRestsUntil = entity.level().getGameTime() + HEALING_REST_TICKS;
		if (entity.isInvulnerable() || entity instanceof Player player && player.getAbilities().invulnerable) {
			return;
		}
		float loss = entity.getMaxHealth() * share;
		float absorbed = Math.min(entity.getAbsorptionAmount(), loss);
		if (entity.getHealth() + absorbed <= loss) {
			lock();
			return;
		}
		entity.setAbsorptionAmount(entity.getAbsorptionAmount() - absorbed);
		entity.setHealth(entity.getHealth() + absorbed - loss);
	}

	private void flash(float strength, Limb limb) {
		flashTicks = 0;
		flashStrength = strength;
		flashLimb = limb;
		sync();
	}

	private void lock() {
		openness = 1.0F;
		lockedTicks = 0;
		owedLoss = 0.0F;
		breathTicks = 0;
		turn(Course.LOCKED);
		EntityActionInstance action = LivingComponentAction.getCurEntityAction(entity);
		if (action != null) {
			action.forceStop();
			action.syncPhaseChanges();
		}
		entity.addEffect(new MobEffectInstance(ModStatusEffects.STUN, LOCKED_TICKS + 1, 0, false, false, false));
	}

	private void tickLocked() {
		lockedTicks++;
		if (lockedTicks == WAVE_TICK) {
			releaseWave();
		}
		if (lockedTicks >= LOCKED_TICKS) {
			settle();
		}
	}

	/** 1.16 VampirismHamonSuicide.perform: the Hamon blast around the body, by the strength of the Hamon in it. */
	private void releaseWave() {
		int strength = hamonStrengthLevel();
		if (strength <= 0) {
			return;
		}
		Level level = entity.level();
		Vec3 center = entity.getBoundingBox().getCenter();
		HamonBlastExplosion explosion = new HamonBlastExplosion(level, entity,
				HamonAbilityHelpers.hamonDamageSource(level, entity, entity),
				center.x, center.y, center.z, WAVE_RADIUS_BLOCKS, StandUserSize.power(entity));
		explosion.setHamonDamage(strength * 0.1F);
		CustomExplosion.explode(explosion);
	}

	private int hamonStrengthLevel() {
		int own = PlayerPower.getPowerData(entity, ModPlayerPowers.HAMON).map(HamonData::getHamonStrengthLevel)
				.or(() -> PlayerPower.getPowerData(entity, ModPlayerPowers.VAMPIRISM).map(VampirismData::getHamonStrengthLevel))
				.orElse(0);
		return Math.max(own, breathStrengthLevel);
	}

	/**
	 * The end of the burst: a death as any other, with its totem, its drops and its message. Whoever cannot die of it
	 * (Creative, a totem) is whole again.
	 */
	void settle() {
		settling = true;
		try {
			float everything = Math.max((entity.getMaxHealth() + entity.getAbsorptionAmount()) * 20.0F, 200.0F);
			// without the user in it: a server without PvP refuses a player's damage to himself
			entity.hurt(DamageUtil.make(entity.level(), ModDamageTypes.HAMON_SUNBURST), everything);
		}
		finally {
			settling = false;
		}
		if (entity.isAlive()) {
			clear();
		}
		else {
			turn(Course.GONE);
		}
	}

	/** Server: the body is whole at once. */
	public void clear() {
		opennessBefore = 0.0F;
		owedLoss = 0.0F;
		breathTicks = 0;
		breathed = false;
		breathStrengthLevel = 0;
		flashTicks = FLASH_TICKS;
		if (lockedTicks != NOT_LOCKED) {
			lockedTicks = NOT_LOCKED;
			entity.removeEffect(ModStatusEffects.STUN);
		}
		turn(Course.WHOLE);
	}

	private void turn(Course next) {
		course = next;
		if (next == Course.WHOLE) {
			openness = 0.0F;
			NOT_WHOLE.remove(this);
		}
		else {
			NOT_WHOLE.add(this);
		}
		sync();
	}

	private void sync() {
		PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, packet());
	}

	@Override
	public void syncToTracking(ServerPlayer trackingPlayer) {
		if (course != Course.WHOLE || flashTicks < FLASH_TICKS) {
			PacketDistributor.sendToPlayer(trackingPlayer, packet());
		}
	}

	@Override
	public void syncToPlayer(ServerPlayer entityAsPlayer) {
		syncToTracking(entityAsPlayer);
	}

	@Override
	public void onPlayerClone(Player newPlayer, boolean wasDeath) {}

	private TrSunburstPacket packet() {
		return new TrSunburstPacket(entity.getId(), course, openness, openingPerTick, lockedTicks, flashTicks, flashStrength, flashLimb);
	}

	/** Client: how things stand on the server now. */
	void read(TrSunburstPacket packet) {
		course = packet.course();
		openness = packet.openness();
		openingPerTick = packet.openingPerTick();
		lockedTicks = packet.lockedTicks();
		flashTicks = packet.flashTicks();
		flashStrength = packet.flashStrength();
		flashLimb = packet.flashLimb();
	}

	private void clientTick() {
		switch (course) {
		case OPENING -> openness = Math.min(openness + openingPerTick, OPEN);
		case CLOSING -> openness = Math.max(openness - 1.0F / RUN_BACK_TICKS, 0.0F);
		case LOCKED -> lockedTicks = Math.min(lockedTicks + 1, LOCKED_TICKS);
		case WHOLE, GONE -> {}
		}
	}
}
