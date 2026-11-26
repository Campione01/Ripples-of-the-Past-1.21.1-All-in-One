package rotp.core.subsystems.mobcontrol;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.api.creature.Bond;
import rotp.core.api.creature.ControlBand;
import rotp.core.api.creature.ControlHandle;
import rotp.core.api.creature.ControlSlot;
import rotp.core.api.creature.CreatureTraits;
import rotp.core.api.creature.Directive;
import rotp.core.api.creature.MobCombatStyle;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.init.ModDataAttachmentTypes;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;

/**
 * The core's transient data on a mob: the live MobControl requests per slot, its control goals, and the cached bond,
 * traits and combat style. Never saved: a reloaded mob gets its goals again when it joins a level, and orders ask for
 * their slots again when they resume.
 */
@ApiStatus.Internal
public final class MobControlState {
	/** The priority of the core's control goals: before every goal of the mob's own. */
	public static final int DIRECTIVE_PRIORITY = -1;
	/** The priority of the Defensive and Aggressive stances' target goal: after a directive, before the mob's own. */
	public static final int BOND_TARGET_PRIORITY = 0;
	private static final int TRAITS_CACHE_TICKS = 100;
	private static final AtomicLong SEQUENCE = new AtomicLong();

	final Mob mob;
	private final EnumMap<ControlSlot, List<Request>> requests = new EnumMap<>(ControlSlot.class);
	private boolean installed;
	boolean installPending;
	@Nullable DirectiveMoveGoal moveGoal;
	@Nullable DirectiveLookGoal lookGoal;
	@Nullable DirectiveTargetGoal targetGoal;
	@Nullable BondTargetGoal bondGoal;

	// CreatureBonds' cache
	@Nullable public Bond bond;
	public long bondCheckedAt = Long.MIN_VALUE;
	public boolean bondDirty = true;
	// CreatureMarks: the mark is computed again at the end of the mob's tick
	public boolean markDirty = true;
	@Nullable public UUID squadOwner;

	private long traits;
	private long traitsAt = Long.MIN_VALUE;
	@Nullable private MobCombatStyle style;
	private long styleAt = Long.MIN_VALUE;

	final StandCombatState standCombat = new StandCombatState();
	final MobStandAIState standAI = new MobStandAIState();
	final BrainDirectiveAdapter.Writes brainWrites = new BrainDirectiveAdapter.Writes();

	public MobControlState(Mob mob) {
		this.mob = mob;
	}

	public static MobControlState get(Mob mob) {
		return mob.getData(ModDataAttachmentTypes.MOB_CONTROL);
	}

	@Nullable
	public static MobControlState existing(Mob mob) {
		return mob.getExistingDataOrNull(ModDataAttachmentTypes.MOB_CONTROL);
	}

	public Mob mob() {
		return mob;
	}

	public boolean isInstalled() {
		return installed;
	}

	/** Adds the control goals to the mob, once. Not to be called from inside its goal selectors' tick. */
	public void install() {
		if (installed) {
			return;
		}
		installed = true;
		installPending = false;
		moveGoal = new DirectiveMoveGoal(mob, this);
		lookGoal = new DirectiveLookGoal(mob, this);
		targetGoal = new DirectiveTargetGoal(mob, this);
		bondGoal = new BondTargetGoal(mob, this);
		mob.goalSelector.addGoal(DIRECTIVE_PRIORITY, moveGoal);
		mob.goalSelector.addGoal(DIRECTIVE_PRIORITY, lookGoal);
		mob.targetSelector.addGoal(DIRECTIVE_PRIORITY, targetGoal);
		mob.targetSelector.addGoal(BOND_TARGET_PRIORITY, bondGoal);
	}

	/** One of the core's control goals. */
	public static boolean isCoreGoal(net.minecraft.world.entity.ai.goal.Goal goal) {
		return goal instanceof DirectiveMoveGoal || goal instanceof DirectiveLookGoal || goal instanceof DirectiveTargetGoal
				|| goal instanceof BondTargetGoal;
	}

	/** Installs at the end of the mob's tick, outside of its AI step. */
	public void installLater() {
		if (!installed) {
			installPending = true;
		}
	}

	public ControlHandle add(ControlSlot slot, ControlBand band, Directive directive, ResourceLocation key) {
		boolean refused = refusesScopedControl();
		Request request = new Request(this, slot, band, directive, key, refused ? 0 : SEQUENCE.incrementAndGet());
		if (refused) {
			request.live = false;
			return request;
		}
		requests.computeIfAbsent(slot, s -> new ArrayList<>()).add(request);
		installLater();
		return request;
	}

	private boolean refusesScopedControl() {
		return PowerAbilityScope.current() != null && PowerEffectImmunity.isImmune(mob, null, Kind.CONTROL);
	}

	/** The live request in charge of the slot: the strongest band, the newest within it. */
	@Nullable
	public Request winner(ControlSlot slot) {
		List<Request> list = requests.get(slot);
		if (list == null || list.isEmpty()) {
			return null;
		}
		Request best = null;
		for (Request request : list) {
			if (best == null || request.band().outranks(best.band())
					|| request.band() == best.band() && request.sequence > best.sequence) {
				best = request;
			}
		}
		return best;
	}

	public boolean hasLiveRequests() {
		for (List<Request> list : requests.values()) {
			if (!list.isEmpty()) {
				return true;
			}
		}
		return false;
	}

	void remove(Request request) {
		List<Request> list = requests.get(request.slot());
		if (list != null) {
			list.remove(request);
		}
	}

	public void releaseAll(ResourceLocation key) {
		for (List<Request> list : requests.values()) {
			for (Request request : List.copyOf(list)) {
				if (request.key().equals(key)) {
					request.release();
				}
			}
		}
	}

	public long traits() {
		long now = mob.level().getGameTime();
		if (traitsAt == Long.MIN_VALUE || now - traitsAt >= TRAITS_CACHE_TICKS || now < traitsAt) {
			traits = CreatureTraits.of(mob);
			traitsAt = now;
		}
		return traits;
	}

	public void forgetTraits() {
		traitsAt = Long.MIN_VALUE;
		styleAt = Long.MIN_VALUE;
	}

	public MobCombatStyle combatStyle() {
		long now = mob.level().getGameTime();
		if (style == null || styleAt == Long.MIN_VALUE || now - styleAt >= TRAITS_CACHE_TICKS || now < styleAt) {
			style = MobCombatClassifier.classify(mob);
			styleAt = now;
		}
		return style;
	}

	/** One live request. */
	public static final class Request implements ControlHandle {
		private final MobControlState state;
		private final ControlSlot slot;
		private final ControlBand band;
		private final ResourceLocation key;
		final long sequence;
		private Directive directive;
		private boolean live = true;
		int repaths;
		int failedPaths;

		private Request(MobControlState state, ControlSlot slot, ControlBand band, Directive directive,
				ResourceLocation key, long sequence) {
			this.state = state;
			this.slot = slot;
			this.band = band;
			this.directive = directive;
			this.key = key;
			this.sequence = sequence;
		}

		@Override
		public ControlSlot slot() {
			return slot;
		}

		@Override
		public ControlBand band() {
			return band;
		}

		@Override
		public ResourceLocation key() {
			return key;
		}

		@Override
		public Directive directive() {
			return directive;
		}

		@Override
		public boolean isLive() {
			return live;
		}

		@Override
		public boolean isInCharge() {
			return live && state.winner(slot) == this;
		}

		@Override
		public void update(Directive directive) {
			if (directive.slot() != slot) {
				throw new IllegalArgumentException("A " + directive.slot() + " directive for the " + slot + " slot");
			}
			if (this.directive != directive) {
				if (live && state.refusesScopedControl()) {
					return;
				}
				this.directive = directive;
				failedPaths = 0;
			}
		}

		@Override
		public void release() {
			if (live) {
				live = false;
				state.remove(this);
			}
		}

		@Override
		public int repaths() {
			return repaths;
		}

		@Override
		public int failedPaths() {
			return failedPaths;
		}
	}
}
