package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;

import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.CommanderProfile;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureBackpacks;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.CreatureWornSlots;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.FollowerRules;
import rotp.core.api.creature.OrderLimits;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderView;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GETransformationEntity;
import rotp.core.init.power.ModStandAbilities;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * The creature layer's test ground: mortal test players on the test's floor, creatures with the test tag, tamed or made
 * by Gold Experience, the blocks and teams it set, and everything taken away again when the test passes or fails. The
 * test profile orders only creatures with the test tag, for players with the commander tag, whose creatures they are.
 */
final class CreatureScene implements GameTestListener, AutoCloseable {
	static final ResourceLocation TEST_PROFILE = JojoMod.resLoc("creature_test");
	static final ResourceLocation LIMITED_PROFILE = JojoMod.resLoc("creature_test_limited");
	static final String TEST_TAG = "jojo_ripples_creature_test";
	static final String LIMITED_TAG = "jojo_ripples_creature_test_limited";
	static final ResourceLocation UNLIMITED_PROFILE = JojoMod.resLoc("creature_test_unlimited");
	static final String UNLIMITED_TAG = "jojo_ripples_creature_test_unlimited";
	/** Past how many blocks the unlimited profile's Recall brings a creature at once. */
	static final double RECALL_TELEPORT = 10.0D;
	static final String COMMANDER_TAG = "jojo_ripples_creature_test_commander";
	/** The follower profile: settings at numbers of its own, a cat takes Stay only (its order list). */
	static final ResourceLocation FOLLOWER_PROFILE = JojoMod.resLoc("creature_test_follower");
	static final String FOLLOWER_TAG = "jojo_ripples_creature_test_follower";
	static final FollowerRules FOLLOWER_RULES = new FollowerRules(true, true, true, 2.0D, 4.0D, 10.0D, 6.0D);
	static final String BACKPACK_TAG = "jojo_ripples_creature_test_backpack";
	static final String SMALL_BACKPACK_TAG = "jojo_ripples_creature_test_small_backpack";
	/** A creature with a worn slot for a carved pumpkin, on its head; with the locked tag it does not come off. */
	static final String WORN_TAG = "jojo_ripples_creature_test_worn";
	static final String WORN_LOCKED_TAG = "jojo_ripples_creature_test_worn_locked";
	static final int BACKPACK_SLOTS = 18;
	static final int SMALL_BACKPACK_SLOTS = 9;
	/** A creature its owner's plain right-click opens (a registered opener). */
	static final String OPENER_TAG = "jojo_ripples_creature_test_opener";
	/** A creature its owner's sneak + right-click opens (a registered opener that wants sneak). */
	static final String SNEAK_OPENER_TAG = "jojo_ripples_creature_test_sneak_opener";
	/** A player whose overall panel lists a stored follower of an add-on's (a registered roster source). */
	static final String ROSTER_SOURCE_TAG = "jojo_ripples_creature_test_roster";
	static final UUID STORED_FOLLOWER = UUID.fromString("5f0c9a8e-3d1b-4c6e-9a2f-7b8d0e1c2a3b");
	static final int ATTACK_COOLDOWN = 0;
	static final int LIMITED_FOLLOW_COOLDOWN = 100;
	static final float LIMITED_STAY_STAMINA = 5.0F;
	private static final double SPAN = 14.0D;
	private static final int CLEAR_HEIGHT = 12;
	private static boolean profilesRegistered;

	final GameTestHelper helper;
	final ServerLevel level;
	private final BlockPos cell;
	private final List<Entity> entities = new ArrayList<>();
	private final List<TestPlayer> players = new ArrayList<>();
	private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
	private final List<PlayerTeam> teams = new ArrayList<>();
	private final List<StandPower> powers = new ArrayList<>();
	private final List<Object> listeners = new ArrayList<>();
	private final List<Runnable> cleanups = new ArrayList<>();
	private boolean closed;

	private CreatureScene(GameTestHelper helper, BlockPos cell) {
		this.helper = helper;
		this.level = helper.getLevel();
		this.cell = cell;
	}

	/**
	 * A scene off the test grid, in a lane of its own (GameTestChunkTickets), on the flat world's ground: the grid's one-block
	 * cells stand 6 blocks apart inside barrier boxes, where walking creatures and players do not fit. Its chunks tick
	 * entities before the scene begins.
	 */
	static CreatureScene open(GameTestHelper helper, int lane) {
		registerProfiles();
		BlockPos cell = GameTestChunkTickets.offGridCell(helper, lane);
		Vec3 centre = Vec3.atBottomCenterOf(cell);
		new GameTestChunkTickets(helper).hold(centre.add(-SPAN, 0.0D, -SPAN), centre.add(SPAN, 0.0D, SPAN));
		CreatureScene scene = new CreatureScene(helper, cell);
		helper.testInfo.addListener(scene);
		scene.clearGround();
		return scene;
	}

	// the flat world grows villages: a scene stands on bare grass, alone
	private void clearGround() {
		int span = (int) SPAN;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
		for (int x = -span; x <= span; x++) {
			for (int z = -span; z <= span; z++) {
				for (int y = 0; y <= CLEAR_HEIGHT; y++) {
					pos.set(cell.getX() + x, cell.getY() + y, cell.getZ() + z);
					if (!level.getBlockState(pos).isAir()) {
						level.setBlock(pos, air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					}
				}
				pos.set(cell.getX() + x, cell.getY() - 1, cell.getZ() + z);
				if (!level.getBlockState(pos).is(Blocks.GRASS_BLOCK)) {
					level.setBlock(pos, grass, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				}
			}
		}
		AABB area = new AABB(cell).inflate(SPAN, CLEAR_HEIGHT, SPAN);
		level.getEntitiesOfClass(Entity.class, area, entity -> !(entity instanceof Player)).forEach(Entity::discard);
	}

	private static synchronized void registerProfiles() {
		if (profilesRegistered) {
			return;
		}
		profilesRegistered = true;
		CommanderProfile.Builder test = CommanderProfile.builder(TEST_PROFILE)
				.issuer((player, creature) -> player.getTags().contains(COMMANDER_TAG)
						&& creature.getTags().contains(TEST_TAG) && CreatureBonds.isBondedTo(creature, player.getUUID()))
				.maxCreaturesPerOrder(CreatureOrders.MAX_CREATURES_PER_ORDER)
				.stamina(CommanderProfile.StaminaPayer.FREE);
		test.order(CoreOrders.FOLLOW.getId(), OrderLimits.of(600, 0, 0.0F));
		test.order(CoreOrders.STAY.getId(), OrderLimits.of(6000, 0, 0.0F));
		test.order(CoreOrders.GO_TO.getId(), OrderLimits.of(1200, 0, 0.0F));
		test.order(CoreOrders.ATTACK.getId(), OrderLimits.of(600, ATTACK_COOLDOWN, 0.0F));
		test.order(CoreOrders.GUARD.getId(), OrderLimits.of(3600, 0, 0.0F));
		test.order(CoreOrders.STANCE.getId(), OrderLimits.of(6000, 0, 0.0F));
		test.order(CoreOrders.RECALL.getId(), OrderLimits.of(0, 0, 0.0F));
		test.order(CoreOrders.CLEAR.getId(), OrderLimits.of(0, 0, 0.0F));
		test.order(CoreOrders.DISGUISE.getId(), OrderLimits.of(2400, 0, 0.0F));
		if (CreatureOrders.type(CreatureFollowerPanelGameTests.NAMED_MODE_ORDER) != null) {
			OrderLimits modeLimits = OrderLimits.of(600, 0, 0.0F);
			test.birthOrderSlots(1)
					.order(CreatureFollowerPanelGameTests.NAMED_MODE_ORDER, modeLimits)
					.order(CreatureFollowerPanelGameTests.OPEN_MODE_ORDER, modeLimits);
		}
		CreatureOrders.registerProfile(test.build());
		CreatureOrders.registerProfile(CommanderProfile.builder(LIMITED_PROFILE)
				.issuer((player, creature) -> player.getTags().contains(COMMANDER_TAG)
						&& creature.getTags().contains(LIMITED_TAG) && CreatureBonds.isBondedTo(creature, player.getUUID()))
				.order(CoreOrders.FOLLOW.getId(), OrderLimits.of(600, LIMITED_FOLLOW_COOLDOWN, 0.0F))
				.order(CoreOrders.STAY.getId(), OrderLimits.of(600, 0, LIMITED_STAY_STAMINA))
				.build());
		// the owner: 「恐龍指令一般無時間限制」
		CreatureOrders.registerProfile(CommanderProfile.builder(UNLIMITED_PROFILE)
				.issuer((player, creature) -> player.getTags().contains(COMMANDER_TAG)
						&& creature.getTags().contains(UNLIMITED_TAG) && CreatureBonds.isBondedTo(creature, player.getUUID()))
				.order(CoreOrders.STAY.getId(), OrderLimits.unlimited(0, 0.0F))
				.order(CoreOrders.ATTACK.getId(), OrderLimits.unlimited(0, 0.0F))
				.order(CoreOrders.RECALL.getId(), OrderLimits.unlimited(0, 0.0F))
				.recallTeleport(RECALL_TELEPORT)
				.maxCreaturesPerOrder(CreatureOrders.MAX_CREATURES_PER_ORDER)
				.stamina(CommanderProfile.StaminaPayer.FREE)
				.build());
		CreatureOrders.registerProfile(CommanderProfile.builder(FOLLOWER_PROFILE)
				.issuer((player, creature) -> player.getTags().contains(COMMANDER_TAG)
						&& creature.getTags().contains(FOLLOWER_TAG) && CreatureBonds.isBondedTo(creature, player.getUUID()))
				.order(CoreOrders.FOLLOW.getId(), OrderLimits.of(600, 0, 0.0F))
				.order(CoreOrders.STAY.getId(), OrderLimits.unlimited(0, 0.0F))
				.order(CoreOrders.ATTACK.getId(), OrderLimits.unlimited(0, 0.0F))
				.order(CoreOrders.HUNT.getId(), OrderLimits.unlimited(0, 0.0F))
				.maxCreaturesPerOrder(CreatureOrders.MAX_CREATURES_PER_ORDER)
				.stamina(CommanderProfile.StaminaPayer.FREE)
				.followerRules(FOLLOWER_RULES)
				.creaturePage(true)
				.orderList((player, creature) -> creature instanceof Cat ? List.of(CoreOrders.STAY.getId())
						: List.of(CoreOrders.FOLLOW.getId(), CoreOrders.STAY.getId(), CoreOrders.ATTACK.getId(),
								CoreOrders.HUNT.getId()))
				.build());
		CreatureBackpacks.register(JojoMod.resLoc("creature_test_backpack"), mob -> mob.getTags().contains(BACKPACK_TAG)
				? BACKPACK_SLOTS : mob.getTags().contains(SMALL_BACKPACK_TAG) ? SMALL_BACKPACK_SLOTS : 0);
		CreatureWornSlots.register(JojoMod.resLoc("creature_test_worn"), new WornPumpkin());
		CreaturePanels.registerOpener(JojoMod.resLoc("creature_test_opener"), mob -> mob.getTags().contains(OPENER_TAG),
				false);
		CreaturePanels.registerOpener(JojoMod.resLoc("creature_test_sneak_opener"),
				mob -> mob.getTags().contains(SNEAK_OPENER_TAG), true);
		CreaturePanels.registerRosterSource(JojoMod.resLoc("creature_test_roster"),
				player -> player.getTags().contains(ROSTER_SOURCE_TAG) ? List.of(storedRow(player)) : List.of());
	}

	private static final class WornPumpkin implements CreatureWornSlots.WornSlot {
		@Override
		public boolean has(Mob creature) {
			return creature.getTags().contains(WORN_TAG);
		}

		@Override
		public boolean fits(ItemStack stack) {
			return stack.is(Items.CARVED_PUMPKIN);
		}

		@Override
		public ResourceLocation icon() {
			return ResourceLocation.withDefaultNamespace("item/empty_armor_slot_helmet");
		}

		@Override
		public Component name() {
			return Items.CARVED_PUMPKIN.getDescription();
		}

		@Override
		public ItemStack get(Mob creature) {
			return creature.getItemBySlot(EquipmentSlot.HEAD);
		}

		@Override
		public boolean mayPut(ServerPlayer player, Mob creature) {
			return player.getTags().contains(COMMANDER_TAG);
		}

		@Override
		public boolean mayTake(ServerPlayer player, Mob creature) {
			return !creature.getTags().contains(WORN_LOCKED_TAG);
		}

		@Override
		public void set(ServerPlayer player, Mob creature, ItemStack stack) {
			creature.setItemSlot(EquipmentSlot.HEAD, stack);
		}
	}

	// a follower an add-on keeps stored, far from its owner
	private static FollowerRow storedRow(ServerPlayer owner) {
		return new FollowerRow(STORED_FOLLOWER, -1, BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.PIG), null, null, 10.0F,
				10.0F, owner.level().dimension().location(), owner.position().add(200.0D, 0.0D, 0.0D), false, false,
				FollowerMode.IDLE, null, List.of(), List.of(), 0);
	}

	/** A point of the scene's ground, in blocks from its centre. */
	Vec3 at(double x, double z) {
		return Vec3.atBottomCenterOf(cell).add(x, 0.0D, z);
	}

	BlockPos blockAt(int x, int z) {
		return BlockPos.containing(at(x, z));
	}

	TestPlayer player(String name, Vec3 pos) {
		TestPlayer player = new TestPlayer(level, name);
		player.setGameMode(GameType.SURVIVAL);
		player.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		player.addTag(COMMANDER_TAG);
		helper.assertTrue(level.addFreshEntity(player), "CREATURE premise: could not add the player " + name);
		players.add(player);
		return player;
	}

	<T extends Mob> T mob(EntityType<T> type, Vec3 pos, boolean ai) {
		T mob = type.create(level);
		helper.assertTrue(mob != null, "CREATURE premise: could not create " + type);
		mob.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		mob.setPersistenceRequired();
		mob.setNoAi(!ai);
		mob.addTag(TEST_TAG);
		helper.assertTrue(level.addFreshEntity(mob), "CREATURE premise: could not add " + type);
		entities.add(mob);
		return mob;
	}

	<T extends Entity> T entity(EntityType<T> type, Vec3 pos) {
		T entity = type.create(level);
		helper.assertTrue(entity != null, "CREATURE premise: could not create " + type);
		entity.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
		helper.assertTrue(level.addFreshEntity(entity), "CREATURE premise: could not add " + type);
		entities.add(entity);
		return entity;
	}

	/** A tamed animal of the follower profile's (not the test profile's), with a backpack or not. */
	<T extends TamableAnimal> T follower(EntityType<T> type, Player owner, Vec3 pos, boolean ai, boolean backpack) {
		T animal = tamed(type, owner, pos, ai);
		animal.removeTag(TEST_TAG);
		animal.addTag(FOLLOWER_TAG);
		if (backpack) {
			animal.addTag(BACKPACK_TAG);
		}
		CreatureBonds.invalidate(animal);
		return animal;
	}

	<T extends TamableAnimal> T tamed(EntityType<T> type, Player owner, Vec3 pos, boolean ai) {
		T animal = mob(type, pos, ai);
		animal.setTame(true, false);
		animal.setOwnerUUID(owner.getUUID());
		CreatureBonds.invalidate(animal);
		return animal;
	}

	/** Gold Experience given to the player, out or not, with stamina that never ends. */
	StandPower goldExperience(TestPlayer player, boolean summon) {
		return stand(player, JojoMod.resLoc("gold_experience"), summon);
	}

	/** This Stand given to the player, out or not, with stamina that never ends. */
	StandPower stand(TestPlayer player, ResourceLocation standId, boolean summon) {
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(standId);
		helper.assertTrue(type != null, "CREATURE premise: missing the Stand " + standId);
		player.getAbilities().instabuild = true;
		StandPower power = PowerClass.STAND.attachGet(player);
		StandPowerTransitions.Result inserted = StandPowerTransitions.insert(power, new StandInstance(type));
		helper.assertTrue(inserted.status() == StandPowerTransitions.Status.APPLIED,
				"CREATURE premise: could not give " + standId + ": " + inserted.status());
		powers.add(power);
		if (summon) {
			helper.assertTrue(type.summon(player, power), "CREATURE premise: could not summon " + standId);
		}
		return power;
	}

	/** This Stand given to a mob, not summoned (a mob Stand user's). */
	StandPower mobStand(Mob mob, ResourceLocation standId) {
		StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(standId);
		helper.assertTrue(type != null, "CREATURE premise: missing the Stand " + standId);
		StandPower power = PowerClass.STAND.attachGet(mob);
		StandPowerTransitions.Result inserted = StandPowerTransitions.insert(power, new StandInstance(type));
		helper.assertTrue(inserted.status() == StandPowerTransitions.Status.APPLIED,
				"CREATURE premise: could not give " + standId + " to " + mob + ": " + inserted.status());
		powers.add(power);
		return power;
	}

	/** A Gold Experience record of the creature, made now (or at the given game time). */
	GECreatedLifeformEffect lifeform(StandPower power, Mob creature) {
		GECreatedLifeformEffect effect = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(level);
		effect.setSourceItem(new ItemStack(Items.STICK));
		effect.withTarget(creature);
		power.userStandEffects.addEffect(effect);
		CreatureBonds.invalidate(creature);
		return effect;
	}

	/**
	 * A Gold Experience record of a creature just born the way it was made (the follow mode of its making, the birth
	 * orders its creator picked): its user's effects tick once, which hands the record its creature and the orders.
	 */
	GECreatedLifeformEffect lifeformBorn(StandPower power, Mob creature, @Nullable Entity followed,
			@Nullable GETransformationEntity.FollowTargetMode mode, List<BirthOrder> birthOrders) {
		GECreatedLifeformEffect effect = ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().create(level);
		effect.setSourceItem(new ItemStack(Items.STICK));
		if (followed != null && mode != null) {
			effect.setFollowTarget(followed.getUUID(), mode);
		}
		effect.setBirthOrders(birthOrders);
		effect.withTarget(creature);
		power.userStandEffects.addEffect(effect);
		CreatureBonds.invalidate(creature);
		power.userStandEffects.tick();
		return effect;
	}

	GECreatedLifeformEffect lifeformCreatedAt(StandPower power, Mob creature, long createdAt) {
		CompoundTag nbt = new CompoundTag();
		nbt.putString("Type", ModStandAbilities.EFFECT_GE_CREATED_LIFEFORM.get().registryKey.toString());
		nbt.putInt("TickCount", 0);
		nbt.putUUID("Target", creature.getUUID());
		nbt.putLong("GECreatedTime", createdAt);
		GECreatedLifeformEffect effect = (GECreatedLifeformEffect) rotp.core.entityattachment.custom_effect.EntityCustomEffect
				.fromNBT(nbt, level);
		// the target first: the effect's start puts it on the creature's list of records (StandEffectsTarget)
		effect.withTarget(creature);
		power.userStandEffects.addEffect(effect);
		CreatureBonds.invalidate(creature);
		return effect;
	}

	void block(BlockPos pos, BlockState state) {
		blocks.putIfAbsent(pos.immutable(), level.getBlockState(pos));
		level.setBlockAndUpdate(pos, state);
	}

	PlayerTeam team(String name, boolean friendlyFire, Player... members) {
		PlayerTeam team = level.getScoreboard().addPlayerTeam(name + "_" + UUID.randomUUID().toString().substring(0, 8));
		team.setAllowFriendlyFire(friendlyFire);
		for (Player member : members) {
			level.getScoreboard().addPlayerToTeam(member.getScoreboardName(), team);
		}
		teams.add(team);
		return team;
	}

	/** A listener on the NeoForge bus for the test's length. */
	<E extends net.neoforged.bus.api.Event> void listen(Class<E> event, java.util.function.Consumer<E> listener) {
		NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, true, event, listener);
		listeners.add(listener);
	}

	void onClose(Runnable cleanup) {
		cleanups.add(cleanup);
	}

	DamageSource mobAttack(Mob attacker) {
		return level.damageSources().mobAttack(attacker);
	}

	OrderView imposed(Mob creature, CreatureOrderType type, OrderParam param, Player issuer, int ticks) {
		OrderView view = CreatureOrders.impose(creature, type, param, issuer.getUUID(), TEST_PROFILE, ticks, false, false);
		helper.assertTrue(view != null, "CREATURE premise: the " + type + " order did not begin");
		return view;
	}

	@Override
	public void close() {
		if (closed) {
			return;
		}
		closed = true;
		for (Object listener : listeners) {
			NeoForge.EVENT_BUS.unregister(listener);
		}
		listeners.clear();
		try {
			cleanups.forEach(Runnable::run);
			for (StandPower power : powers) {
				for (StandEffectInstance effect : List.copyOf(power.userStandEffects.getEffects())) {
					power.userStandEffects.removeEffect(effect);
				}
				if (power.isSummoned() && power.getPowerType() != null && power.getUser() != null) {
					power.getPowerType().forceUnsummon(power.getUser(), power);
				}
			}
		}
		finally {
			entities.forEach(Entity::discard);
			for (TestPlayer player : players) {
				AABB around = player.getBoundingBox().inflate(16.0D);
				level.getEntitiesOfClass(Entity.class, around,
						entity -> !(entity instanceof Player) && (entity.getTags().contains(TEST_TAG)
								|| entity instanceof net.minecraft.world.entity.item.ItemEntity))
						.forEach(Entity::discard);
			}
			players.forEach(Entity::discard);
			blocks.forEach((pos, state) -> level.setBlockAndUpdate(pos, state));
			for (PlayerTeam team : teams) {
				level.getScoreboard().removePlayerTeam(team);
			}
		}
	}

	@Override
	public void testStructureLoaded(GameTestInfo test) {}

	@Override
	public void testPassed(GameTestInfo test, GameTestRunner runner) {
		close();
	}

	@Override
	public void testFailed(GameTestInfo test, GameTestRunner runner) {
		close();
	}

	@Override
	public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) {
		close();
	}

	/**
	 * A player that can be hurt from its first tick (a fake player keeps its spawn shelter for ever, for it never ticks
	 * as a server player does), and who may harm other players by the team rule unless {@link #pvp} is off.
	 */
	static final class TestPlayer extends FakePlayer {
		boolean pvp = true;
		/** What his action bar was told, oldest first. */
		final List<Component> actionBar = new ArrayList<>();
		/** What the server sent him since recordPackets (nothing goes anywhere). */
		final List<CustomPacketPayload> sent = new ArrayList<>();
		/** The client's copy of the last menu opened, made from the data the server would send. */
		@Nullable net.minecraft.world.inventory.AbstractContainerMenu clientMenu;
		private int openedMenus;

		TestPlayer(ServerLevel level, String name) {
			super(level, new GameProfile(UUID.randomUUID(), name));
			try {
				Field shelter = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
				shelter.setAccessible(true);
				shelter.setInt(this, 0);
			}
			catch (ReflectiveOperationException error) {
				throw new IllegalStateException("CREATURE premise: could not end the test player's spawn shelter", error);
			}
		}

		/** From now on keeps what the server sends him, as a fake player's connection would not. */
		void recordPackets() {
			new RecordingListener(this, sent);
		}

		<T extends CustomPacketPayload> List<T> sent(Class<T> type) {
			return sent.stream().filter(type::isInstance).map(type::cast).toList();
		}

		@Override
		public boolean isInvulnerableTo(DamageSource source) {
			return false;
		}

		@Override
		public void displayClientMessage(Component message, boolean overlay) {
			if (overlay) {
				actionBar.add(message);
			}
		}

		/** Whether the action bar was told this translation key last. */
		boolean lastToldKey(String key) {
			return !actionBar.isEmpty() && actionBar.get(actionBar.size() - 1).getContents() instanceof TranslatableContents told
					&& told.getKey().equals(key);
		}

		/**
		 * A fake player opens no menu; the test player keeps the one opened as a server player would (its client data
		 * written and read back into the client's copy), with no client to tell.
		 */
		@Override
		public java.util.OptionalInt openMenu(@Nullable net.minecraft.world.MenuProvider provider,
				@Nullable java.util.function.Consumer<net.minecraft.network.RegistryFriendlyByteBuf> extraDataWriter) {
			if (provider == null) {
				return java.util.OptionalInt.empty();
			}
			if (containerMenu != inventoryMenu) {
				doCloseContainer();
			}
			int id = ++openedMenus;
			net.minecraft.world.inventory.AbstractContainerMenu menu = provider.createMenu(id, getInventory(), this);
			if (menu == null) {
				return java.util.OptionalInt.empty();
			}
			if (extraDataWriter != null) {
				net.minecraft.network.RegistryFriendlyByteBuf buf = new net.minecraft.network.RegistryFriendlyByteBuf(
						io.netty.buffer.Unpooled.buffer(), registryAccess());
				try {
					extraDataWriter.accept(buf);
					clientMenu = menu.getType().create(id, getInventory(), buf);
				}
				finally {
					buf.release();
				}
			}
			containerMenu = menu;
			return java.util.OptionalInt.of(id);
		}

		@Override
		public boolean canHarmPlayer(Player other) {
			if (!pvp) {
				return false;
			}
			Team mine = getTeam();
			Team theirs = other.getTeam();
			return mine == null || !mine.isAlliedTo(theirs) || mine.isAllowFriendlyFire();
		}
	}

	/** A fake player's connection that keeps the payloads sent to them; it sends nothing, but counts as a client's. */
	static final class RecordingListener extends ServerGamePacketListenerImpl {
		private final List<CustomPacketPayload> sent;

		RecordingListener(ServerPlayer player, List<CustomPacketPayload> sent) {
			super(player.server, new Connection(PacketFlow.SERVERBOUND) {
				@Override
				public void setListenerForServerboundHandshake(PacketListener listener) {}
			}, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
			this.sent = sent;
		}

		@Override
		public boolean isAcceptingMessages() {
			return true;
		}

		@Override
		public void tick() {}

		@Override
		public void resetPosition() {}

		@Override
		public void disconnect(Component reason) {}

		@Override
		public void onDisconnect(DisconnectionDetails details) {}

		@Override
		public void teleport(double x, double y, double z, float yaw, float pitch) {}

		@Override
		public void teleport(double x, double y, double z, float yaw, float pitch, Set<RelativeMovement> relative) {}

		@Override
		public void send(Packet<?> packet) {
			record(packet);
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
			record(packet);
		}

		private void record(Packet<?> packet) {
			if (packet instanceof ClientboundCustomPayloadPacket custom) {
				sent.add(custom.payload());
			}
			else if (packet instanceof ClientboundBundlePacket bundle) {
				bundle.subPackets().forEach(this::record);
			}
		}
	}
}
