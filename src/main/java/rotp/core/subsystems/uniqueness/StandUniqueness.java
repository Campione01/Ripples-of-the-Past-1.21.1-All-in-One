package rotp.core.subsystems.uniqueness;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Either;

import rotp.core.JojoModConfig;
import rotp.core.api.entity.HostIdChangedEvent;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.api.stand.AppearedStands;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.MutationQuery;
import rotp.core.api.stand.StandSlots;
import rotp.core.api.stand.StandUniquenessApi;
import rotp.core.api.stand.StandUniquenessApi.FixedStandMobPolicy;
import rotp.core.api.stand.StandUniquenessApi.MobStandSource;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.core.JojoMod;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.powersystem.standpower.StandUtil.AwakeningRoll;
import rotp.core.powersystem.standpower.slots.StandSlotHolder;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry.Holding;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry.Reservation;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry.Snapshot;

import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The owner's uniqueness rules (R773; R778, room #860): never two true users of one Stand at the same time, by any means,
 * players or creatures. Those who already share one keep it until one of them changes; a Stand of their own family (a form,
 * an act, an evolution) is never a new one. Which creatures count, and that those nobody has met give way, is
 * {@link CreatureStands}' part.
 */
public final class StandUniqueness {
	public static final ResourceLocation VETO_ID = JojoMod.resLoc("stand_uniqueness");
	private static final StandPowerTransitions.MutationVeto VETO = StandUniqueness::vetoes;
	private static final ThreadLocal<int[]> OVERRIDES = ThreadLocal.withInitial(() -> new int[1]);
	private static final Map<ResourceLocation, Function<MinecraftServer, UUID>> OUTSIDE_HOLDERS = new ConcurrentHashMap<>();
	private static final long DAY_MILLIS = 24L * 60L * 60L * 1000L;
	private static boolean playersCountInTests = true;

	private StandUniqueness() {}

	private static JojoModConfig.Common config() {
		return JojoModConfig.getCommonConfigInstance(false);
	}

	public static void registerVeto() {
		StandPowerTransitions.registerMutationVeto(VETO_ID, VETO);
	}

	/** Whether a player's Stand is kept from other players at all. */
	private static boolean playersCount() {
		return playersCountInTests && config().uniquePlayerStands.get();
	}

	/** Game tests share one world, where every cell brings a player with the Stand it needs. */
	@ApiStatus.Internal
	public static void setPlayersCountForTests(boolean count) {
		playersCountInTests = count;
	}

	/** Whether only one player at a time may have a Stand of this family, see {@link StandFamilies#identityOf}. */
	public static boolean isOneAtATime(ResourceLocation family) {
		return playersCount() && StandFamilies.families().members()
				.getOrDefault(family, List.of(family)).stream().noneMatch(StandFamilies::isExempt);
	}

	/** A player the rules count: a server player on the server's player list (by UUID, so a respawn's clone too), never a fake one. */
	public static boolean isCounted(@Nullable Entity entity) {
		return entity instanceof ServerPlayer player && !(entity instanceof FakePlayer)
				&& player.getServer() != null && player.getServer().getPlayerList().getPlayer(player.getUUID()) != null;
	}

	/** Another player whose Stand of this family keeps it from others; null when there is none. */
	@Nullable
	public static UUID otherHolder(MinecraftServer server, ResourceLocation standId, @Nullable UUID except) {
		return otherHolder(server, standId, except != null ? Set.of(except) : Set.of(), false);
	}

	@Nullable
	private static UUID otherHolder(MinecraftServer server, ResourceLocation standId, Set<UUID> except, boolean exact) {
		if (StandFamilies.isExempt(standId)) {
			return null;
		}
		ResourceLocation identity = exact ? standId : StandFamilies.identityOf(standId);
		Snapshot snapshot = PlayerStandRegistry.get(server).snapshot();
		long now = System.currentTimeMillis();
		for (Map.Entry<UUID, Holding> entry : snapshot.holdings().entrySet()) {
			if (except.contains(entry.getKey()) || !blocks(entry.getKey(), entry.getValue(), snapshot, now)) {
				continue;
			}
			if (entry.getValue().heldIds().anyMatch(id -> !StandFamilies.isExempt(id)
					&& identity.equals(exact ? id : StandFamilies.identityOf(id)))) {
				return entry.getKey();
			}
		}
		return null;
	}

	private static boolean blocks(UUID player, Holding holding, Snapshot snapshot, long now) {
		if (snapshot.online().contains(player)) {
			return true;
		}
		if (!config().offlinePlayersHold.get()) {
			return false;
		}
		int expiryDays = config().offlineHoldExpiryDays.get();
		return expiryDays <= 0 || now - holding.lastSeen() <= expiryDays * DAY_MILLIS;
	}

	/** Whether the player's own entries (equipped or reserved) are of this Stand's family. */
	public static boolean holdsFamily(MinecraftServer server, UUID player, ResourceLocation standId) {
		Holding holding = PlayerStandRegistry.get(server).holding(player);
		if (holding == null) {
			return false;
		}
		ResourceLocation identity = StandFamilies.identityOf(standId);
		return holding.heldIds().anyMatch(id -> StandFamilies.identityOf(id).equals(identity));
	}

	/** The player or creature who keeps this Stand from them, or null when they may get it. */
	@Nullable
	public static UUID blockingHolder(LivingEntity user, ResourceLocation standId) {
		return blockingHolder(user, standId, false);
	}

	/**
	 * As {@link #blockingHolder}, asked before the Stand they have is cleared away for this one: a Stand they share with
	 * somebody is theirs no more by then. What is reserved for a player, and a creature's extra slots, a clear leaves alone.
	 */
	@Nullable
	public static UUID blockingHolderOnceCleared(LivingEntity user, ResourceLocation standId) {
		if (!isBound(user)) {
			return null;
		}
		Stream<ResourceLocation> staying;
		if (user instanceof ServerPlayer) {
			Holding holding = PlayerStandRegistry.get(user.getServer()).holding(user.getUUID());
			staying = holding != null ? holding.reservations().stream().map(Reservation::standId) : Stream.empty();
		}
		else {
			staying = StandSlots.powers(user).stream().filter(power -> power.getSlot() != 0)
					.flatMap(power -> power.getStandInstance().stream()).map(StandInstance::getStandId);
		}
		ResourceLocation family = StandFamilies.identityOf(standId);
		return staying.anyMatch(id -> StandFamilies.identityOf(id).equals(family)) ? null : otherHolder(user, standId, false);
	}

	/** Whether the rule asks about them now. */
	private static boolean isBound(LivingEntity user) {
		return !user.level().isClientSide() && OVERRIDES.get()[0] == 0
				&& (user instanceof ServerPlayer ? isCounted(user) : CreatureStands.isCounted(user));
	}

	@Nullable
	private static UUID blockingHolder(LivingEntity user, ResourceLocation standId, boolean exact) {
		if (!isBound(user)) {
			return null;
		}
		if (!exact && (user instanceof ServerPlayer ? holdsFamily(user.getServer(), user.getUUID(), standId)
				: CreatureStands.isAmong(CreatureStands.standsOf(user), standId, false))) {
			return null;
		}
		return otherHolder(user, standId, exact);
	}

	/**
	 * Somebody else who has the Stand and counts against this player or creature, also when it is a form of their own.
	 *
	 * @param exact whether only this very form counts, not its family
	 */
	@Nullable
	public static UUID otherHolder(LivingEntity user, ResourceLocation standId, boolean exact) {
		return otherHolder(user, standId, Set.of(user.getUUID()), exact);
	}

	/** @param except who does not count, themselves among them */
	@Nullable
	static UUID otherHolder(LivingEntity user, ResourceLocation standId, Set<UUID> except, boolean exact) {
		MinecraftServer server = user.getServer();
		UUID outside = outsideHolder(server, standId);
		if (outside != null && !except.contains(outside)) {
			return outside;
		}
		// asked only now: a Stand that is in nobody's power is exempt among those who have one in theirs
		if (StandFamilies.isExempt(standId)) {
			return null;
		}
		if (user instanceof ServerPlayer ? playersCount() : CreatureStands.count()) {
			UUID player = otherHolder(server, standId, except, exact);
			if (player != null) {
				return player;
			}
		}
		return CreatureStands.count() ? CreatureStands.holder(server, standId, except, exact) : null;
	}

	/** See {@link StandUniquenessApi#registerOutsideHolder}. */
	public static void registerOutsideHolder(ResourceLocation standId, Function<MinecraftServer, UUID> holder) {
		Objects.requireNonNull(holder, "holder");
		if (OUTSIDE_HOLDERS.putIfAbsent(Objects.requireNonNull(standId, "standId"), holder) != null) {
			throw new IllegalStateException("Whoever has " + standId + " outside of any power is told already");
		}
	}

	@Nullable
	private static UUID outsideHolder(MinecraftServer server, ResourceLocation standId) {
		for (Map.Entry<ResourceLocation, Function<MinecraftServer, UUID>> entry : OUTSIDE_HOLDERS.entrySet()) {
			if (StandUniquenessApi.isSameStand(entry.getKey(), standId)) {
				UUID holder = entry.getValue().apply(server);
				if (holder != null) {
					return holder;
				}
			}
		}
		return null;
	}

	public static boolean canPlayerGain(ServerPlayer player, ResourceLocation standId) {
		return blockingHolder(player, standId) == null;
	}

	public static Optional<Component> refusal(ServerPlayer player, ResourceLocation standId) {
		return refusal(player, standId, false);
	}

	public static Optional<Component> exactStandRefusal(ServerPlayer player, ResourceLocation standId) {
		return refusal(player, standId, true);
	}

	private static Optional<Component> refusal(ServerPlayer player, ResourceLocation standId, boolean exact) {
		UUID holder = blockingHolder(player, standId, exact);
		return holder == null ? Optional.empty()
				: Optional.of(heldMessage(player.getServer(), standId, holder, revealsHolderTo(player)));
	}

	public static <T> List<T> filterForPlayer(Player player, List<T> pool, Function<T, ResourceLocation> standId) {
		if (!(player instanceof ServerPlayer serverPlayer) || !isCounted(player)) {
			return pool;
		}
		return pool.stream().filter(entry -> canPlayerGain(serverPlayer, standId.apply(entry))).toList();
	}

	/** As {@link #filterForPlayer}, for a Stand that takes the place of the one they have, see {@link #blockingHolderOnceCleared}. */
	public static List<StandType> filterForReplacement(Player player, List<StandType> pool) {
		return pool.stream().filter(stand -> blockingHolderOnceCleared(player, stand.getId()) == null).toList();
	}

	/** Whether a creature that has no Stand yet may get this one. */
	public static boolean canMobGain(MinecraftServer server, ResourceLocation standId, MobStandSource source) {
		if (source == MobStandSource.LIFEFORM_COPY) {
			return true;
		}
		return outsideHolder(server, standId) == null && (StandFamilies.isExempt(standId)
				|| (!config().mobsAvoidPlayerStands.get() || otherHolder(server, standId, null) == null)
				&& (!CreatureStands.count() || CreatureStands.holder(server, standId, Set.of(), false) == null));
	}

	public static FixedStandMobPolicy fixedStandMobPolicy() {
		return config().fixedStandMobsWhenBlocked.get();
	}

	/** A mob whose Stand is fixed: may it get it now. True off the server. */
	public static boolean fixedStandMobMayGet(LivingEntity mob, StandType stand, MobStandSource source) {
		MinecraftServer server = mob.getServer();
		return server == null || mob.level().isClientSide() || canMobGain(server, stand.getId(), source);
	}

	public static <T> List<T> filterForMob(MinecraftServer server, List<T> pool, Function<T, ResourceLocation> standId,
			MobStandSource source) {
		return pool.stream().filter(entry -> canMobGain(server, standId.apply(entry), source)).toList();
	}

	/**
	 * The Stand an arrow gives at the end of its virus, which it chose minutes before: that one while it is still allowed,
	 * else another roll for a player, else null.
	 */
	@Nullable
	public static StandType standAtArrowGrant(LivingEntity entity, StandType chosen) {
		if (entity instanceof Player player) {
			return playerStandAtArrowGrant(player, chosen).result().left().orElse(null);
		}
		if (entity.getServer() == null) {
			return chosen;
		}
		return (isFixedStandMob(entity) || isStillDrawn(entity.getServer(), chosen.getId()))
				&& canMobGain(entity.getServer(), chosen.getId(), MobStandSource.ARROW) ? chosen : null;
	}

	private static boolean isStillDrawn(MinecraftServer server, ResourceLocation standId) {
		return !StandUniquenessApi.isOnExcludedDisc(server, standId) && !AppearedStands.isKeptFromArrows(server, standId);
	}

	/** Somebody else or a disc can take the chosen Stand while the virus runs. */
	public static AwakeningRoll playerStandAtArrowGrant(Player player, @Nullable StandType chosen) {
		if (chosen != null && isStillDrawn(player.getServer(), chosen.getId())
				&& (!(player instanceof ServerPlayer serverPlayer) || canPlayerGain(serverPlayer, chosen.getId()))) {
			return new AwakeningRoll(Either.left(chosen), false, null);
		}
		return StandUtil.rollAwakening(player, player.getRandom());
	}

	/** The owner's ruling (R773 pass 4d): a Coco Jumbo never gets another Stand, a random roll included, on the server. */
	public static boolean refusesCocoJumboStand(@Nullable LivingEntity user, ResourceLocation standId) {
		return user != null && !user.level().isClientSide() && user.getType() == ModEntityTypes.COCO_JUMBO_TURTLE.get()
				&& !ModStands.MR_PRESIDENT.getId().equals(standId);
	}

	/** The core's mobs whose Stand is fixed: the Coco Jumbo turtle (Mr. President) and the kid (Boy II Man). */
	public static boolean isFixedStandMob(Entity entity) {
		return entity.getType() == ModEntityTypes.COCO_JUMBO_TURTLE.get() || entity.getType() == ModEntityTypes.RPS_KID.get();
	}

	/** The last check inside StandPower: a direct grant no path above refused. Logged, not shown. */
	public static boolean refusesDirectGain(@Nullable LivingEntity user, ResourceLocation standId) {
		if (refusesCocoJumboStand(user, standId)) {
			JojoMod.getLogger().info("Kept {} from a Coco Jumbo: its only Stand is Mr. President", standId);
			return true;
		}
		if (user == null || user.level().isClientSide()) {
			return false;
		}
		UUID holder = blockingHolder(user, standId);
		if (holder == null) {
			return false;
		}
		JojoMod.getLogger().info("Stand uniqueness: kept {} from {}, {} holds it", standId, user.getScoreboardName(),
				holderName(user.getServer(), holder).getString());
		return true;
	}

	private static boolean vetoes(MutationQuery query) {
		LivingEntity target = query.target();
		// a creature that turns takes its own Stand along
		if (target == null || StandPowerTransitions.TURNING_SOURCE.equals(query.context().source())) {
			return false;
		}
		ResourceLocation standId = query.replacement().getStandId();
		UUID holder = blockingHolder(target, standId);
		if (holder == null) {
			return false;
		}
		MinecraftServer server = target.getServer();
		if (target instanceof ServerPlayer player) {
			player.displayClientMessage(heldMessage(server, standId, holder, revealsHolderTo(player)), true);
		}
		if (query.context().actor() instanceof ServerPlayer actor && actor != target) {
			actor.displayClientMessage(heldMessage(server, standId, holder, revealsHolderTo(actor)), true);
		}
		return true;
	}

	/** Players read "another player", operators the name, unless revealHolderToPlayers. */
	public static boolean revealsHolderTo(ServerPlayer viewer) {
		return config().revealHolderToPlayers.get() || viewer.hasPermissions(2);
	}

	public static Component heldMessage(MinecraftServer server, ResourceLocation standId, UUID holder, boolean reveal) {
		return reveal
				? Component.translatable("jojo.uniqueness.held_by", standName(standId), holderName(server, holder))
				: Component.translatable("jojo.uniqueness.held", standName(standId));
	}

	public static Component standName(ResourceLocation standId) {
		StandType type = StandType.fromId(standId);
		return type != null ? type.name.get() : Component.translatable(Util.makeDescriptionId("stand", standId));
	}

	public static Component holderName(MinecraftServer server, UUID holder) {
		ServerPlayer online = server.getPlayerList().getPlayer(holder);
		if (online != null) {
			return online.getDisplayName();
		}
		Holding holding = PlayerStandRegistry.get(server).holding(holder);
		if (holding != null && !holding.name().isEmpty()) {
			return Component.literal(holding.name());
		}
		Entity creature = CreatureStands.find(server, holder);
		if (creature != null) {
			return creature.getDisplayName();
		}
		CreatureStandRegistry.Row row = CreatureStandRegistry.get(server).row(holder);
		return row != null ? Component.translatable(Util.makeDescriptionId("entity", row.kind())) : Component.literal(holder.toString());
	}

	/** Lets the Stand changes made inside it make a second user: an operator's forced grant. */
	public static OverrideScope override() {
		OVERRIDES.get()[0]++;
		return new OverrideScope();
	}

	public static final class OverrideScope implements AutoCloseable {
		private boolean closed;

		private OverrideScope() {}

		@Override
		public void close() {
			if (!closed) {
				closed = true;
				OVERRIDES.get()[0]--;
			}
		}
	}

	/** Records the player's Stands as his power has them now. A dead player whose Stand does not stay with him holds none. */
	public static void sync(ServerPlayer player) {
		// a player's copy outside the world (EntitySimulations) has his UUID: his entry is not its to change
		if (!isCounted(player) || EntitySimulations.isSimulated(player)) {
			return;
		}
		StandPower power = StandPower.get(player);
		ResourceLocation equipped = null;
		ResourceLocation loanReserved = null;
		if (power != null) {
			Optional<StandInstance> stand = power.getStandInstance();
			if (stand.isPresent() && !losesStandAtDeath(player, power)) {
				equipped = stand.get().getStandId();
			}
			loanReserved = power.reservedStandDuringLoan();
		}
		PlayerStandRegistry registry = PlayerStandRegistry.get(player.getServer());
		registry.update(player.getUUID(), player.getGameProfile().getName(), System.currentTimeMillis(), equipped, loanReserved,
				StandFamilies::identityOf);
		Holding holding = registry.holding(player.getUUID());
		if (holding != null) {
			CreatureStands.unmetGiveWay(player, holding.heldIds().toList());
		}
	}

	/**
	 * Records an offline player's Stands as saved player data has them, for data that is about to take his file's
	 * place: a rewind of the whole world writes it there only with the world's next save, so his file cannot be asked
	 * yet. His name and his last-seen time stay.
	 */
	public static void syncOffline(MinecraftServer server, UUID player, CompoundTag saved) {
		if (!HistoryPreservation.isPlayerAttachmentKept(savedKey(ModDataAttachmentTypes.STAND_POWER.get()))) {
			rederive(server, PlayerStandRegistry.get(server), player, saved, System.currentTimeMillis());
		}
	}

	/**
	 * Puts back the entry of an offline player whom a rewind of the whole world leaves as they are: it goes back with
	 * the world's saved data, and what the player holds does not.
	 *
	 * @param before their entry right before the rewind; null for none
	 */
	public static void keepOffline(MinecraftServer server, UUID player, @Nullable Holding before) {
		PlayerStandRegistry.get(server).replace(player, before);
	}

	/**
	 * Takes Stands out of the saved data of a creature or a player.
	 *
	 * @param saved   the data, which is changed
	 * @param present what they are now, as saved: a Stand they still have is not asked about. Null for one who is gone
	 * @param which   asked with the id of each Stand
	 * @return whether a Stand was taken out
	 */
	public static boolean takeStandsOut(CompoundTag saved, @Nullable CompoundTag present,
			Predicate<ResourceLocation> which) {
		Set<ResourceLocation> kept = present != null ? savedStands(present) : Set.of();
		Predicate<CompoundTag> goes = power -> {
			ResourceLocation standId = standId(power.getCompound("StandInstance"));
			return standId != null && !kept.contains(standId) && which.test(standId);
		};
		CompoundTag power = savedAttachment(saved, ModDataAttachmentTypes.STAND_POWER.get());
		boolean own = goes.test(power);
		if (own) {
			StandPower.takeStandOut(power);
		}
		boolean extra = StandSlotHolder.takeStandsOut(savedAttachment(saved, ModDataAttachmentTypes.STAND_SLOTS.get()), goes);
		return own || extra;
	}

	/** The Stands in the saved data of a creature or a player, by id, those in extra slots too. */
	public static Set<ResourceLocation> savedStands(CompoundTag saved) {
		Set<ResourceLocation> stands = new LinkedHashSet<>();
		List<CompoundTag> powers = new ArrayList<>(
				StandSlotHolder.savedPowers(savedAttachment(saved, ModDataAttachmentTypes.STAND_SLOTS.get())));
		powers.add(savedAttachment(saved, ModDataAttachmentTypes.STAND_POWER.get()));
		for (CompoundTag power : powers) {
			ResourceLocation standId = standId(power.getCompound("StandInstance"));
			if (standId != null) {
				stands.add(standId);
			}
		}
		return stands;
	}

	private static CompoundTag savedAttachment(CompoundTag saved, AttachmentType<?> attachment) {
		return saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompound(savedKey(attachment));
	}

	private static String savedKey(AttachmentType<?> attachment) {
		return String.valueOf(NeoForgeRegistries.ATTACHMENT_TYPES.getKey(attachment));
	}

	/**
	 * Whether a disc, a player or a creature has this Stand or a form of it, so that nobody else can be given it again.
	 *
	 * @param leaving discs, players and creatures, by id, that do not count: they will have it no more once what the caller
	 *                is about to do is done
	 */
	public static boolean isHeldElsewhere(MinecraftServer server, ResourceLocation standId, Set<UUID> leaving) {
		ResourceLocation identity = StandFamilies.identityOf(standId);
		return StandHolders.get(server).standsOnDiscs(leaving).stream()
				.anyMatch(id -> StandFamilies.identityOf(id).equals(identity))
				|| otherHolder(server, standId, leaving, false) != null
				|| CreatureStands.count() && CreatureStands.holder(server, standId, leaving, false) != null;
	}

	static Set<ResourceLocation> heldBefore(@Nullable Holding holding) {
		return holding == null ? Set.of() : holding.heldIds().collect(Collectors.toSet());
	}

	/**
	 * Rebuilds every player's entry from the players' own data: an online player's from his power, an offline one's from
	 * his saved player file, and adds the holders of a file the registry did not know (not in a single player world, where
	 * they are entered as they join). For whatever restores or edits the players' files behind the registry's back; call it on the server thread once the files are back. A rewind of the
	 * whole world does not need it and must not call it at once: it settles the registry itself, player by player
	 * (WholeWorldRewind), because the files of players who are offline then still hold their later data. Reservations
	 * stay, except those of a player who now holds a Stand of another family. A registry entry whose player has no file
	 * is kept. Returns the players whose entry changed.
	 */
	public static int resyncFromPlayerData(MinecraftServer server) {
		PlayerStandRegistry registry = PlayerStandRegistry.get(server);
		Map<UUID, Holding> before = registry.snapshot().holdings();
		Set<UUID> seen = new LinkedHashSet<>();
		Set<UUID> online = new LinkedHashSet<>(registry.snapshot().online());
		server.getPlayerList().getPlayers().forEach(player -> online.add(player.getUUID()));
		for (UUID uuid : online) {
			ServerPlayer player = server.getPlayerList().getPlayer(uuid);
			if (isCounted(player)) {
				seen.add(uuid);
				sync(player);
			}
		}
		Path playerData = server.getWorldPath(LevelResource.PLAYER_DATA_DIR);
		if (Files.isDirectory(playerData)) {
			try (Stream<Path> files = Files.list(playerData)) {
				for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".dat")).toList()) {
					UUID player = uuidOf(file);
					if (player == null || !seen.add(player)) {
						continue;
					}
					// as for a world that had no registry yet: the file may be of an earlier name of the host
					if (server.isSingleplayer() && registry.holding(player) == null) {
						continue;
					}
					try {
						CompoundTag saved = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
						rederive(server, registry, player, saved, Files.getLastModifiedTime(file).toMillis());
					}
					catch (IOException | RuntimeException e) {
						JojoMod.getLogger().warn("Stand uniqueness: could not read the player file {}", file, e);
					}
				}
			}
			catch (IOException e) {
				JojoMod.getLogger().warn("Stand uniqueness: could not list {}", playerData, e);
			}
		}
		Map<UUID, Holding> after = registry.snapshot().holdings();
		Set<UUID> changed = new LinkedHashSet<>();
		before.forEach((player, holding) -> {
			Holding now = after.get(player);
			if (now == null || !Objects.equals(holding.equipped(), now.equipped()) || !Objects.equals(holding.loanReserved(), now.loanReserved())
					|| !holding.reservations().equals(now.reservations())) {
				changed.add(player);
			}
		});
		after.keySet().stream().filter(player -> !before.containsKey(player)).forEach(changed::add);
		if (!changed.isEmpty()) {
			JojoMod.getLogger().info("Stand uniqueness: resynced from the players' data, {} entries changed", changed.size());
		}
		return changed.size();
	}

	/** The Stands a saved player file holds, as sync reads them from a live power. */
	private static void rederive(MinecraftServer server, PlayerStandRegistry registry, UUID player, CompoundTag saved, long fileTime) {
		CompoundTag power = saved.getCompound(AttachmentHolder.ATTACHMENTS_NBT_KEY)
				.getCompound(savedKey(ModDataAttachmentTypes.STAND_POWER.get()));
		ResourceLocation equipped = standId(power.getCompound("StandInstance"));
		ResourceLocation loanReserved = standId(power.getCompound("TemporaryStandLoan").getCompound("OriginalStand"));
		// saved on the death screen with a Stand that does not stay: it is gone at the respawn
		if (equipped != null && saved.getFloat("Health") <= 0.0F && saved.contains("Health", Tag.TAG_ANY_NUMERIC)
				&& !keepsStandFromOfflineDeath(server, player, saved, registry.holding(player))) {
			equipped = null;
		}
		registry.rederive(player, fileTime, equipped, loanReserved, StandFamilies::identityOf);
	}

	private static boolean keepsStandFromOfflineDeath(MinecraftServer server, UUID player, CompoundTag saved,
			@Nullable Holding previous) {
		ResourceLocation dimensionId = ResourceLocation.tryParse(saved.getString("Dimension"));
		ServerLevel savedLevel = dimensionId != null ? server.getLevel(ResourceKey.create(Registries.DIMENSION, dimensionId)) : null;
		ServerLevel level = savedLevel != null ? savedLevel : server.overworld();
		GameType mode = GameType.byId(saved.getInt("playerGameType"));
		String name = previous != null && !previous.name().isEmpty() ? previous.name() : "OfflinePlayer";
		// Load the original player data without connecting a player or creating server stats and advancement entries.
		Player owner = new Player(level, level.getSharedSpawnPos(), level.getSharedSpawnAngle(), new GameProfile(player, name)) {
			@Override
			public boolean isSpectator() {
				return mode == GameType.SPECTATOR;
			}

			@Override
			public boolean isCreative() {
				return mode.isCreative();
			}
		};
		owner.load(saved);
		StandPower power = StandPower.get(owner);
		StandType type = power != null ? power.getPowerType() : null;
		return type != null && type.keepOnDeath(power);
	}

	@Nullable
	private static ResourceLocation standId(CompoundTag stand) {
		return stand.contains("stand_type", Tag.TAG_STRING) ? ResourceLocation.tryParse(stand.getString("stand_type")) : null;
	}

	@Nullable
	private static UUID uuidOf(Path file) {
		String name = file.getFileName().toString();
		try {
			return UUID.fromString(name.substring(0, name.length() - ".dat".length()));
		}
		catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static boolean losesStandAtDeath(ServerPlayer player, StandPower power) {
		if (!player.isDeadOrDying()) {
			return false;
		}
		StandType type = power.getPowerType();
		return type == null || !type.keepOnDeath(power);
	}

	/**
	 * The host of a single player world gets the data the world was saved with, whatever name or account they play under now
	 * (PlayerList.load). They are the one it was saved of, and what was held for that one is theirs.
	 *
	 * @param world the player data of the world, null if it has none
	 */
	@ApiStatus.Internal
	public static void hostGoesOn(ServerPlayer host, @Nullable CompoundTag world) {
		UUID before = world != null && world.hasUUID(Entity.UUID_TAG) ? world.getUUID(Entity.UUID_TAG) : null;
		if (before == null || before.equals(host.getUUID())) {
			return;
		}
		MinecraftServer server = host.getServer();
		PlayerStandRegistry.get(server).goesOnAs(before, host.getUUID(), host.getGameProfile().getName(), System.currentTimeMillis());
		StandHolders.get(server).setHeld(before, null);
		NeoForge.EVENT_BUS.post(new HostIdChangedEvent(host, before));
	}

	public static void reserve(ServerPlayer owner, ResourceLocation standId, String key) {
		if (isCounted(owner)) {
			PlayerStandRegistry.get(owner.getServer()).reserve(owner.getUUID(), owner.getGameProfile().getName(),
					System.currentTimeMillis(), new Reservation(key, standId));
		}
	}

	public static boolean release(MinecraftServer server, UUID owner, String key) {
		return PlayerStandRegistry.get(server).releaseReservation(owner, key);
	}

	/** An operator's release of an offline player's every entry. Null if he had none. */
	@Nullable
	public static Holding releaseAll(MinecraftServer server, UUID player) {
		return PlayerStandRegistry.get(server).remove(player);
	}

	/** The families more than one player holds, with their holders: duplicates from before the rules, or by an operator's word. */
	public static Map<ResourceLocation, List<UUID>> duplicates(MinecraftServer server) {
		Map<ResourceLocation, Set<UUID>> holders = new LinkedHashMap<>();
		PlayerStandRegistry.get(server).snapshot().holdings().forEach((player, holding) ->
				holding.heldIds().filter(id -> !StandFamilies.isExempt(id))
						.forEach(id -> holders.computeIfAbsent(StandFamilies.identityOf(id), __ -> new LinkedHashSet<>()).add(player)));
		Map<ResourceLocation, List<UUID>> shared = new LinkedHashMap<>();
		holders.forEach((family, players) -> {
			if (players.size() > 1) {
				shared.put(family, new ArrayList<>(players));
			}
		});
		return shared;
	}

	@EventBusSubscriber(modid = JojoMod.MOD_ID)
	public static final class Events {
		private Events() {}

		@SubscribeEvent
		public static void onCommonSetup(FMLCommonSetupEvent event) {
			registerVeto();
		}

		@SubscribeEvent
		public static void onAddReloadListeners(AddReloadListenerEvent event) {
			event.addListener(new StandFamilies.Loader());
			event.addListener(new SinnerQuotas.Loader());
		}

		// ahead of everybody who looks at their login for what is kept by their id
		@SubscribeEvent(priority = EventPriority.HIGHEST)
		public static void onHostLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
			if (event.getEntity() instanceof ServerPlayer player && isCounted(player)
					&& player.getServer().isSingleplayerOwner(player.getGameProfile())) {
				hostGoesOn(player, player.getServer().getWorldData().getLoadedPlayerTag());
			}
		}

		@SubscribeEvent
		public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
			if (event.getEntity() instanceof ServerPlayer player && isCounted(player)) {
				MinecraftServer server = player.getServer();
				PlayerStandRegistry.get(server).setOnline(player.getUUID(), true, System.currentTimeMillis());
				sync(player);
			}
		}

		@SubscribeEvent
		public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
			if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer) && player.getServer() != null) {
				PlayerStandRegistry.get(player.getServer()).setOnline(player.getUUID(), false, System.currentTimeMillis());
			}
		}

		// after EventHandler.onPlayerClone has copied the power, or left it empty
		@SubscribeEvent(priority = EventPriority.LOWEST)
		public static void onClone(PlayerEvent.Clone event) {
			if (event.getEntity() instanceof ServerPlayer player) {
				sync(player);
			}
		}

		// a death that takes the Stand frees it at once, not at the respawn
		@SubscribeEvent(priority = EventPriority.LOWEST)
		public static void onDeath(LivingDeathEvent event) {
			if (event.getEntity() instanceof ServerPlayer player) {
				sync(player);
			}
		}

		@SubscribeEvent
		public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
			if (event.getEntity() instanceof ServerPlayer player) {
				sync(player);
			}
		}
	}
}
