package rotp.core.gametest;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;

import rotp.core.api.soul.SoulAscensionSuppressionProviders;
import rotp.core.core.EventHandler;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModStatusEffects;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.resolve.ResolveModeEffect;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.soul.SoulEntity;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * "Fate Is a Sleeping Slave" (jojo/sleeping_slave): a Stand user who dies in Resolve and whose soul rises in the golden
 * ascension. Resolve counts as it was at the death, also when a time stop holds the soul back until time resumes; a soul
 * the death takes (The World Over Heaven's kills, a sinner vessel's harvest) never rises and grants nothing. Advancements
 * are granted to real server players only, so these users are real ones whose packets go nowhere.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SoulAscensionAdvancementGameTests {
	private static final String BATCH = "soul_advancement";
	private static final String SLEEPING_SLAVE = "jojo/sleeping_slave";
	private static final ResourceLocation TEST_PROVIDER = JojoMod.resLoc("gametest_resolve_soul_plunder");
	private static final Set<UUID> PLUNDERED = ConcurrentHashMap.newKeySet();
	private static boolean providerRegistered;

	private SoulAscensionAdvancementGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulRisingFromAResolveDeathGrantsSleepingSlave(GameTestHelper helper) {
		AdvancementHolder slave = advancement(helper, SLEEPING_SLAVE);
		Optional<AdvancementType> frame = slave.value().display().map(DisplayInfo::getType);
		check(helper, frame.equals(Optional.of(AdvancementType.CHALLENGE))
				&& slave.value().parent().equals(Optional.of(JojoMod.resLoc("jojo/resolve"))),
				SLEEPING_SLAVE + " is a " + frame + " under " + slave.value().parent() + "; expected a challenge under jojo/resolve");
		User user = new User(helper, new BlockPos(1, 2, 1));
		try {
			user.entersResolve();
			check(helper, !user.has(slave), "Entering Resolve granted " + SLEEPING_SLAVE + " before any death");
			user.dies(helper.getLevel().damageSources().generic());
			check(helper, user.souls() == 1, "A Stand user who died in Resolve has " + user.souls() + " rising souls, not one");
			check(helper, user.has(advancement(helper, "jojo/soul")) && user.has(slave),
					"A Stand user whose soul rose from a death in Resolve has jojo/soul " + user.has(advancement(helper, "jojo/soul"))
							+ " and " + SLEEPING_SLAVE + " " + user.has(slave) + "; expected both");
		}
		finally {
			user.close();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void deathOutsideResolveDoesNotGrantSleepingSlave(GameTestHelper helper) {
		AdvancementHolder slave = advancement(helper, SLEEPING_SLAVE);
		User user = new User(helper, new BlockPos(1, 2, 1));
		try {
			helper.assertTrue(ResolveModeEffect.getResolveEffectLvl(user.player) < 0, "Fixture: the Stand user is in Resolve");
			user.dies(helper.getLevel().damageSources().generic());
			check(helper, user.souls() == 1 && user.has(advancement(helper, "jojo/soul")),
					"After a death outside Resolve " + user.souls() + " souls rose and jojo/soul is "
							+ user.has(advancement(helper, "jojo/soul")) + "; the soul rises as ever");
			check(helper, !user.has(slave), "A death outside Resolve granted " + SLEEPING_SLAVE);
		}
		finally {
			user.close();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20, batch = BATCH)
	public static void soulTakenAtAResolveDeathDoesNotGrantSleepingSlave(GameTestHelper helper) {
		registerTestProvider();
		AdvancementHolder slave = advancement(helper, SLEEPING_SLAVE);
		AdvancementHolder soul = advancement(helper, "jojo/soul");
		User struck = new User(helper, new BlockPos(1, 2, 1));
		User plundered = new User(helper, new BlockPos(3, 2, 3));
		PLUNDERED.add(plundered.player.getUUID());
		try {
			struck.entersResolve();
			plundered.entersResolve();
			struck.dies(soulTaking(helper.getLevel()));
			plundered.dies(helper.getLevel().damageSources().generic());
			check(helper, struck.souls() == 0 && plundered.souls() == 0,
					"Souls taken at a death in Resolve still rose: " + struck.souls() + " by the damage type, "
							+ plundered.souls() + " by the provider");
			check(helper, !struck.has(slave) && !plundered.has(slave) && !struck.has(soul) && !plundered.has(soul),
					"A taken soul granted " + SLEEPING_SLAVE + " (damage type " + struck.has(slave) + ", provider "
							+ plundered.has(slave) + ") or jojo/soul (" + struck.has(soul) + ", " + plundered.has(soul) + ")");
		}
		finally {
			PLUNDERED.remove(plundered.player.getUUID());
			struck.close();
			plundered.close();
		}
		helper.succeed();
	}

	// one user leaves Resolve and another enters it while time holds their souls back; the stop ends in this tick
	@GameTest(template = "empty", timeoutTicks = 20, batch = GameTestBatches.TIME_STOP)
	public static void resolveCountsAsItWasAtTheDeathWhenTimeHoldsTheSoul(GameTestHelper helper) {
		AdvancementHolder slave = advancement(helper, SLEEPING_SLAVE);
		ServerLevel level = helper.getLevel();
		TimeStopState timeStops = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
		User resolute = new User(helper, new BlockPos(1, 2, 1));
		User late = new User(helper, new BlockPos(3, 2, 3));
		int stop = -7_772_000 - resolute.player.getId();
		try {
			resolute.entersResolve();
			helper.assertTrue(timeStops.tryPutInstance(new TimeStopState.Instance(stop, 200, 200,
					new ChunkPos(resolute.player.blockPosition()), 2, -1, "sleeping_slave_test")), "Fixture: could not stop time");
			timeStops.reconcileFrozenEntity(resolute.player);
			timeStops.reconcileFrozenEntity(late.player);
			helper.assertTrue(timeStops.shouldFreeze(resolute.player) && timeStops.shouldFreeze(late.player),
					"Fixture: the Stand users are not stopped in time");
			resolute.dies(level.damageSources().generic());
			late.dies(level.damageSources().generic());
			helper.assertTrue(resolute.souls() == 0 && late.souls() == 0, "Fixture: the souls did not wait for time to resume");
			check(helper, !resolute.has(slave), SLEEPING_SLAVE + " was granted while time held the soul back");
			resolute.player.removeEffect(ModStatusEffects.RESOLVE);
			late.entersResolve();
			timeStops.unfreezeEntity(resolute.player);
			timeStops.unfreezeEntity(late.player);
			check(helper, resolute.souls() == 1 && late.souls() == 1,
					"When time resumed " + resolute.souls() + " and " + late.souls() + " souls rose; expected one each");
			check(helper, resolute.has(slave) && !late.has(slave),
					"When time resumed " + SLEEPING_SLAVE + " went to the user who died in Resolve: " + resolute.has(slave)
							+ ", to the user who entered Resolve after the death: " + late.has(slave)
							+ "; Resolve counts as it was at the death");
		}
		finally {
			timeStops.removeInstance(stop);
			resolute.close();
			late.close();
		}
		helper.succeed();
	}

	private static AdvancementHolder advancement(GameTestHelper helper, String name) {
		AdvancementHolder holder = helper.getLevel().getServer().getAdvancements().get(JojoMod.resLoc(name));
		helper.assertTrue(holder != null, "Missing advancement " + name);
		return holder;
	}

	private static synchronized void registerTestProvider() {
		if (!providerRegistered) {
			SoulAscensionSuppressionProviders.register(TEST_PROVIDER, query -> PLUNDERED.contains(query.victim().getUUID()));
			providerRegistered = true;
		}
	}

	// damage of a type in the suppression tag, which the core alone leaves empty
	private static DamageSource soulTaking(ServerLevel level) {
		return new DamageSource(level.damageSources().generic().typeHolder()) {
			@Override
			public boolean is(TagKey<DamageType> tag) {
				return SoulAscensionSuppressionProviders.DAMAGE_TAG.equals(tag) || super.is(tag);
			}
		};
	}

	private static void check(GameTestHelper helper, boolean ok, String message) {
		helper.assertTrue(ok, message);
	}

	// a Stand user whose soul can ascend, dying through the core's death handler
	private static final class User {
		final GameTestHelper helper;
		final ServerPlayer player;
		final StandPower power;

		User(GameTestHelper helper, BlockPos at) {
			this.helper = helper;
			player = new RealPlayer(helper.getLevel());
			power = PowerClass.STAND.attachGet(player);
			Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(at));
			player.moveTo(pos.x, pos.y, pos.z, 0, 0);
			player.setGameMode(GameType.SURVIVAL);
			power.setStand(ModStands.STAR_PLATINUM.get());
			power.setResolveLevel(1);
			helper.assertTrue(power.canSpawnSoulOnDeath(), "Fixture: the Stand user's soul cannot spawn");
		}

		void entersResolve() {
			player.addEffect(new MobEffectInstance(ModStatusEffects.RESOLVE, 400));
			helper.assertTrue(ResolveModeEffect.getResolveEffectLvl(player) >= 0, "Fixture: the Stand user is not in Resolve");
		}

		void dies(DamageSource source) {
			player.setHealth(0.0F);
			EventHandler.onLivingDeath(new LivingDeathEvent(player, source));
		}

		int souls() {
			return helper.getLevel().getEntitiesOfClass(SoulEntity.class, player.getBoundingBox().inflate(16.0D),
					soul -> soul.isAlive() && soul.getOriginEntity() == player).size();
		}

		boolean has(AdvancementHolder advancement) {
			return player.getAdvancements().getOrStartProgress(advancement).isDone();
		}

		void close() {
			for (SoulEntity soul : helper.getLevel().getEntitiesOfClass(SoulEntity.class, player.getBoundingBox().inflate(16.0D),
					soul -> soul.getOriginEntity() == player)) {
				soul.discard();
			}
			for (ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(4.0D))) {
				item.discard();
			}
			power.setStand(null);
			player.getAdvancements().stopListening();
			player.discard();
		}
	}

	private static final class RealPlayer extends ServerPlayer {
		RealPlayer(ServerLevel level) {
			super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "SleepingSlave"), ClientInformation.createDefault());
			this.connection = new SilentConnection(level, this);
		}
	}

	private static final class SilentConnection extends ServerGamePacketListenerImpl {
		SilentConnection(ServerLevel level, ServerPlayer player) {
			super(level.getServer(), openConnection(), player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
		}

		// as GameTestHelper.makeMockServerPlayerInLevel: a live channel, so channel lookups do not fail
		private static Connection openConnection() {
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			return connection;
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
		}
	}
}
