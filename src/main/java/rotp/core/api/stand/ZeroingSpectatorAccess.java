package rotp.core.api.stand;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.network.s2c.TrZeroingSpectatorAccessPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.entityaction.EntityActionInstance;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.util.functions.JojoModUtil;

/** Admission for a registered zeroing ability while its user is an erased or bound spectator. */
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class ZeroingSpectatorAccess {
	private static final Map<ResourceLocation, Rule> RULES = new LinkedHashMap<>();
	private static volatile List<Rule> rules = List.of();

	private ZeroingSpectatorAccess() {}

	/**
	 * Registers a server-thread lookup of a live TWOH erasure record belonging to this player.
	 * The rule should verify the record against the player, including that it still holds them as a spectator.
	 */
	public static synchronized Registration register(ResourceLocation owner, Predicate<ServerPlayer> hasErasureRecord) {
		Rule rule = new Rule(Objects.requireNonNull(owner, "owner"),
				Objects.requireNonNull(hasErasureRecord, "hasErasureRecord"));
		if (RULES.putIfAbsent(owner, rule) != null) {
			throw new IllegalArgumentException("Duplicate spectator zeroing rule: " + owner);
		}
		rules = List.copyOf(RULES.values());
		return () -> unregister(rule);
	}

	private static synchronized void unregister(Rule rule) {
		if (RULES.get(rule.owner()) == rule) {
			RULES.remove(rule.owner());
			rules = List.copyOf(RULES.values());
		}
	}

	@FunctionalInterface
	public interface Registration extends AutoCloseable {
		@Override
		void close();
	}

	private record Rule(ResourceLocation owner, Predicate<ServerPlayer> hasErasureRecord) {}

	/** Possession and vessel policies determine which players still have ordinary controls. */
	@ApiStatus.Internal
	public static boolean isRestricted(@Nullable LivingEntity user) {
		if (!(user instanceof Player player)) return false;
		if (PlayerVessels.isBound(player)) return !PlayerVessels.keepsPowers(player);
		return player.isSpectator() && JojoModUtil.getGameModeConsiderPossessing(player) == GameType.SPECTATOR;
	}

	/** Only the current Stand's actual moveset ability can match a registration. */
	public static boolean isZeroingAbility(StandPower power, @Nullable Ability ability) {
		var stand = power.getPowerType();
		return ability != null && stand != null && ability.abilityId.powerClass() == PowerClass.STAND
				&& ZeroingAbilities.isRegistered(stand.getId(), ability.name())
				&& power.getAbility(ability.name()) == ability;
	}

	public static boolean canShow(@Nullable StandPower power) {
		return power != null && eligible(power.getUser()) && power.getMoveset().abilities.values().stream()
				.anyMatch(ability -> isZeroingAbility(power, ability));
	}

	public static boolean allows(@Nullable StandPower power, @Nullable Ability ability) {
		return power != null && isZeroingAbility(power, ability) && eligible(power.getUser());
	}

	@ApiStatus.Internal
	public static boolean allowsInput(LivingEntity user, Ability ability) {
		return !isRestricted(user) || allows(StandPower.get(user), ability);
	}

	/** Rechecks a spectator press after cached selection and input listeners have run. */
	@ApiStatus.Internal
	public static boolean allowsExecution(LivingEntity user, Ability ability, InputMethod method) {
		if (!isRestricted(user)) {
			return true;
		}
		StandPower power = StandPower.get(user);
		if (!allows(power, ability)) {
			return false;
		}
		var check = ability.checkConditions(power);
		return check.isPositive() || method == InputMethod.HOLD && check.shouldContinueHold();
	}

	private static boolean eligible(@Nullable LivingEntity user) {
		if (!isRestricted(user) || !user.isAlive()) {
			return false;
		}
		if (PlayerVessels.isBound(user)) return true;
		if (user instanceof ServerPlayer player) {
			for (Rule rule : rules) {
				try {
					if (rule.hasErasureRecord().test(player)) {
						return true;
					}
				}
				catch (RuntimeException error) {
					JojoMod.getLogger().error("Spectator zeroing rule {} failed.", rule.owner(), error);
				}
			}
		}
		else if (user.level().isClientSide()) {
			return user.getExistingData(ModDataAttachmentTypes.ZEROING_SPECTATOR_ACCESS.get()).orElse(false);
		}
		return false;
	}

	@ApiStatus.Internal
	public static boolean keepSummonedForZeroing(StandPower power) {
		LivingEntity user = power.getUser();
		var stand = power.getSummonedStandEntity();
		return stand != null && (isLiveZeroing(power, LivingComponentAction.getCurEntityAction(user, PowerClass.STAND))
				|| isLiveZeroing(power, LivingComponentAction.getCurEntityAction(stand))
				|| PlayerVessels.isBound(user) && canShow(power));
	}

	private static boolean isLiveZeroing(StandPower power, @Nullable EntityActionInstance action) {
		return action != null && !action.isOver() && action.getPowerUser() == power.getUser()
				&& action.ability instanceof Ability ability && allows(power, ability)
				&& AbilityRefusals.refusal(ability, power) == null;
	}

	@ApiStatus.Internal
	public static void sync(StandPower power) {
		if (power.getUser() instanceof ServerPlayer player) {
			sync(player, power, false);
		}
	}

	@SubscribeEvent
	public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			sync(player, StandPower.get(player), true);
		}
	}

	private static void sync(ServerPlayer player, @Nullable StandPower power, boolean newLevel) {
		var attachment = ModDataAttachmentTypes.ZEROING_SPECTATOR_ACCESS.get();
		boolean previous = player.getExistingData(attachment).orElse(false);
		// A vessel already syncs its own status to the bound player.
		boolean allowed = !PlayerVessels.isBound(player) && canShow(power);
		if (allowed != previous || newLevel && allowed) {
			player.setData(attachment, allowed);
			PacketDistributor.sendToPlayer(player, new TrZeroingSpectatorAccessPacket(allowed, player.level().dimension()));
		}
	}
}
