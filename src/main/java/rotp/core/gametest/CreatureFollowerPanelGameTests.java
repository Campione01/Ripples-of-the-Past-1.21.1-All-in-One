package rotp.core.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

import rotp.core.api.creature.BirthOrder;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureAim;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreatureOutlines;
import rotp.core.api.creature.CreaturePanels;
import rotp.core.api.creature.FollowerMode;
import rotp.core.api.creature.FollowerRow;
import rotp.core.api.creature.FollowerSettings;
import rotp.core.api.creature.OrderGroup;
import rotp.core.api.creature.OrderParam;
import rotp.core.api.creature.OrderParamKind;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.creature.OrderTiming;
import rotp.core.api.creature.OrderView;
import rotp.core.api.creature.Stance;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformRoster;
import rotp.core.network.c2s.ClFollowerPanelPacket;
import rotp.core.network.s2c.TrFollowerRosterPacket;
import rotp.core.network.s2c.TrTargetMarksPacket;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.subsystems.creature.CoreBondProviders;
import rotp.core.subsystems.creature.FollowerMenu;
import rotp.core.subsystems.creature.FollowerPanelRequests;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * The follower panels as the owner rules them (只有恐龍化有單獨可打開的揹包，創造生物只需要總面板): a lifeform has no page,
 * no backpack and opens on no click, and is managed on the overall panel (its age, how long it still counts, its timed
 * orders); what a panel asks of the server is checked and answered to its player alone, at most as often as it may ask;
 * the panels' packets keep everything on the wire; a permanent lifeform is a view-only row its creator may take off.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class CreatureFollowerPanelGameTests {
	static final ResourceLocation NAMED_MODE_ORDER = JojoMod.resLoc("creature_test_named_mode");
	static final ResourceLocation OPEN_MODE_ORDER = JojoMod.resLoc("creature_test_open_mode");
	private static final List<String> MODES = List.of("on_use", "on_approach", "on_order");
	private static final String BATCH = "jojo_ripples_creature_follower";
	private static final String PERMANENCE_BATCH = "jojo_ripples_ge_permanence";
	private static final int OLD_WORLD = GECreatedLifeformEffect.COUNTED_TICKS + 20;

	private CreatureFollowerPanelGameTests() {}

	@SubscribeEvent
	public static void registerOrders(RegisterEvent event) {
		if (Boolean.getBoolean("neoforge.gameTestServer")
				&& JojoMod.MOD_ID.equals(System.getProperty("neoforge.enabledGameTestNamespaces"))) {
			event.register(JojoRegistries.CREATURE_ORDERS_REG_KEY, orders -> {
				orders.register(NAMED_MODE_ORDER, modeOrder().modes(MODES.toArray(String[]::new)).build());
				orders.register(OPEN_MODE_ORDER, modeOrder().param(OrderParamKind.MODE).build());
			});
		}
	}

	private static CreatureOrderType.Builder modeOrder() {
		return CreatureOrderType.builder(OrderGroup.MODIFIER,
				(order, resumed) -> order.creature().addTag("creature_test_mode_" + order.param().mode()))
				.timing(OrderTiming.BOTH);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void anOrderTypesModesAreOfferedAndTheChosenModeTravelsWithTheOrder(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 192);
		CreatureScene.TestPlayer owner = scene.player("NamedModeOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(2, 0), false);
		owner.recordPackets();

		ClFollowerPanelPacket.list().handle(owner);
		FollowerRow offered = find(last(owner).rows(), wolf.getUUID());
		helper.assertTrue(offered != null && offered.offered().contains(NAMED_MODE_ORDER), "The named-mode order was not offered");
		ClFollowerPanelPacket packet = ClFollowerPanelPacket.order(List.of(wolf.getUUID()), NAMED_MODE_ORDER,
				OrderParam.mode("on_approach"));
		roundTrip(scene, buf -> ClFollowerPanelPacket.Handler.STREAM_CODEC.encode(buf, packet),
				ClFollowerPanelPacket.Handler.STREAM_CODEC::decode).handle(owner);
		helper.assertTrue(wolf.getTags().contains("creature_test_mode_on_approach"), "The decoded mode did not reach the order");
		assertMode(helper, CreatureOrders.active(wolf), NAMED_MODE_ORDER, "on_approach");
		TrFollowerRosterPacket reply = last(owner);
		TrFollowerRosterPacket decoded = roundTrip(scene, reply::write, TrFollowerRosterPacket::new);
		FollowerRow changed = find(decoded.rows(), wolf.getUUID());
		helper.assertTrue(changed != null && !decoded.refused(), "The panel did not receive the changed follower");
		assertMode(helper, changed.orders(), NAMED_MODE_ORDER, "on_approach");

		ClFollowerPanelPacket.order(List.of(wolf.getUUID()), NAMED_MODE_ORDER, OrderParam.mode("on_order")).handle(owner);
		assertMode(helper, CreatureOrders.active(wolf), NAMED_MODE_ORDER, "on_order");
		ClFollowerPanelPacket.order(List.of(wolf.getUUID()), NAMED_MODE_ORDER, OrderParam.mode("on_sneeze")).handle(owner);
		assertRefused(helper, last(owner), CreatureOrders.REFUSED_BAD_PARAM);
		assertMode(helper, CreatureOrders.active(wolf), NAMED_MODE_ORDER, "on_order");

		BirthOrder valid = new BirthOrder(NAMED_MODE_ORDER, OrderParam.mode("on_use"));
		BirthOrder invalid = new BirthOrder(NAMED_MODE_ORDER, OrderParam.mode("on_sneeze"));
		helper.assertTrue(CreatureOrders.setBirthPreset(owner, CreatureScene.TEST_PROFILE, List.of(valid)) == null,
				"A declared mode was refused at birth");
		helper.assertTrue(CreatureOrders.REFUSED_BAD_PARAM.equals(
				CreatureOrders.setBirthPreset(owner, CreatureScene.TEST_PROFILE, List.of(invalid))),
				"An undeclared birth mode was accepted");
		helper.assertTrue(CreatureOrders.birthPreset(owner, CreatureScene.TEST_PROFILE).equals(List.of(valid)),
				"The invalid birth mode replaced the preset");
		helper.assertTrue(MODES.equals(CreatureOrders.type(NAMED_MODE_ORDER).modes()),
				"The declared modes are missing or out of order");
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void anOrderTypeWithoutModesTakesAModeAsBefore(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 193);
		CreatureScene.TestPlayer owner = scene.player("OpenModeOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(2, 0), false);
		ClFollowerPanelPacket.order(List.of(wolf.getUUID()), OPEN_MODE_ORDER, OrderParam.mode("Custom Mode")).handle(owner);
		assertMode(helper, CreatureOrders.active(wolf), OPEN_MODE_ORDER, "Custom Mode");
		ClFollowerPanelPacket.order(List.of(wolf.getUUID()), CoreOrders.STANCE.getId(), OrderParam.mode(Stance.PASSIVE.id()))
				.handle(owner);
		assertMode(helper, CreatureOrders.active(wolf), CoreOrders.STANCE.getId(), Stance.PASSIVE.id());
		helper.assertTrue(List.of().equals(CreatureOrders.type(OPEN_MODE_ORDER).modes()),
				"A type without named modes did not publish an empty list");
		helper.succeed();
	}

	private static void assertMode(GameTestHelper helper, List<OrderView> orders, ResourceLocation type, String mode) {
		List<OrderView> matching = orders.stream().filter(order -> order.id().equals(type)).toList();
		helper.assertTrue(matching.size() == 1 && mode.equals(matching.getFirst().param().mode()),
				"Expected " + type + " with mode " + mode + ", got " + matching);
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void theEntityAimedAtWhenThePanelOpensIsOfferedAndTakesTheOrder(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 194);
		CreatureScene.TestPlayer owner = scene.player("PanelAimOwner", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(0, 2), false);
		Zombie target = scene.mob(EntityType.ZOMBIE, scene.at(6, 0), false);
		Zombie next = scene.mob(EntityType.ZOMBIE, scene.at(0, -6), false);
		target.setCustomName(Component.literal("First panel target"));
		owner.recordPackets();

		owner.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
		HitResult hit = CreatureAim.aim(owner);
		helper.assertTrue(hit instanceof EntityHitResult entity && entity.getEntity() == target,
				"The owner's look did not hit the panel target");
		ClFollowerPanelPacket ask = ClFollowerPanelPacket.list(target.getId());
		ClFollowerPanelPacket received = roundTrip(scene, buf -> ClFollowerPanelPacket.Handler.STREAM_CODEC.encode(buf, ask),
				ClFollowerPanelPacket.Handler.STREAM_CODEC::decode);
		received.handle(owner);
		TrFollowerRosterPacket sent = last(owner);
		TrFollowerRosterPacket read = roundTrip(scene, buf -> TrFollowerRosterPacket.Handler.STREAM_CODEC.encode(buf, sent),
				TrFollowerRosterPacket.Handler.STREAM_CODEC::decode);
		TrFollowerRosterPacket.Aimed expected = new TrFollowerRosterPacket.Aimed(target.getUUID(), target.getId(),
				BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.ZOMBIE), target.getName());
		helper.assertTrue(received.aimedEntityId() == target.getId(), "The LIST codec lost the aimed entity ID");
		helper.assertTrue(read.full() && expected.equals(read.aimed()), "The roster did not offer the entity under the crosshair");
		assertPanelAttack(scene, owner, wolf, target);

		int answers = owner.sent(TrFollowerRosterPacket.class).size();
		ClFollowerPanelPacket.list(next.getId()).handle(owner);
		helper.assertTrue(owner.sent(TrFollowerRosterPacket.class).size() == answers, "The second LIST was not rate limited");
		ClFollowerPanelPacket.order(List.of(wolf.getUUID()), CoreOrders.ATTACK.getId(), OrderParam.entity(target)).handle(owner);
		assertRefused(helper, last(owner), CreatureOrders.REFUSED_NO_TARGET);
		assertPanelAttack(scene, owner, wolf, next);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void anAimedEntityOutOfReachOrSightIsNotOfferedNorOrdered(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 195);
		CreatureScene.TestPlayer owner = scene.player("PanelAimLimits", scene.at(0, 0));
		Wolf wolf = scene.tamed(EntityType.WOLF, owner, scene.at(0, -2), false);
		Zombie blocked = scene.mob(EntityType.ZOMBIE, scene.at(6, 0), false);
		Zombie visible = scene.mob(EntityType.ZOMBIE, scene.at(0, 6), false);
		new GameTestChunkTickets(helper).holdChunk(new ChunkPos(scene.blockAt(-80, 0)));
		Zombie far = scene.mob(EntityType.ZOMBIE, scene.at(-80, 0), false);
		scene.block(scene.blockAt(3, 0), Blocks.STONE.defaultBlockState());
		scene.block(scene.blockAt(3, 0).above(), Blocks.STONE.defaultBlockState());
		helper.assertTrue(scene.level.getEntity(far.getId()) == far && owner.hasLineOfSight(far),
				"The distant target must be loaded and visible");
		helper.assertTrue(!owner.hasLineOfSight(blocked) && owner.hasLineOfSight(visible),
				"The wall must block only the intended target");
		owner.recordPackets();

		ClFollowerPanelPacket.list(far.getId()).handle(owner);
		helper.assertTrue(last(owner).full() && last(owner).aimed() == null, "The roster offered an out-of-reach target");
		int interval = FollowerPanelRequests.ASK_INTERVAL + 1;
		helper.runAfterDelay(interval, () -> {
			ClFollowerPanelPacket.list(blocked.getId()).handle(owner);
			helper.assertTrue(last(owner).full() && last(owner).aimed() == null, "The roster offered a target through the wall");
			for (Zombie refused : List.of(blocked, visible)) {
				ClFollowerPanelPacket.order(List.of(wolf.getUUID()), CoreOrders.ATTACK.getId(), OrderParam.entity(refused))
						.handle(owner);
				assertRefused(helper, last(owner), CreatureOrders.REFUSED_NO_TARGET);
			}
			helper.assertTrue(CreatureOrders.active(wolf).isEmpty(), "An unauthorized entity order reached the follower");
		});
		helper.runAfterDelay(2 * interval, () -> {
			ClFollowerPanelPacket.list(visible.getId()).handle(owner);
			helper.assertTrue(last(owner).aimed() != null, "A clear nearby aim was not offered");
		});
		helper.runAfterDelay(3 * interval, () -> {
			ClFollowerPanelPacket.list().handle(owner);
			helper.assertTrue(last(owner).full() && last(owner).aimed() == null, "A plain LIST retained the previous aim");
			ClFollowerPanelPacket.order(List.of(wolf.getUUID()), CoreOrders.ATTACK.getId(), OrderParam.entity(visible))
					.handle(owner);
			assertRefused(helper, last(owner), CreatureOrders.REFUSED_NO_TARGET);
			helper.succeed();
		});
	}

	private static void assertPanelAttack(CreatureScene scene, CreatureScene.TestPlayer owner, Wolf wolf, Zombie target) {
		ClFollowerPanelPacket.order(List.of(wolf.getUUID()), CoreOrders.ATTACK.getId(), OrderParam.entity(target)).handle(owner);
		scene.helper.assertTrue(!last(owner).refused() && CreatureOrders.active(wolf).stream().anyMatch(
				order -> order.id().equals(CoreOrders.ATTACK.getId()) && target.getUUID().equals(order.param().entityId())),
				"The follower did not take the order with the aimed entity");
	}

	private static void assertRefused(GameTestHelper helper, TrFollowerRosterPacket answer, String reason) {
		helper.assertTrue(answer.refused() && answer.notice() != null
				&& answer.notice().getContents() instanceof TranslatableContents text
				&& (OrderResult.REFUSAL_PREFIX + reason).equals(text.getKey()),
				"Expected " + reason + ", got " + answer.notice());
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void aLifeformHasNoPageNorBackpackAndIsOrderedFromTheOverallPanel(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 182);
		CreatureScene.TestPlayer owner = scene.player("LifeformPanelOwner", scene.at(0, 0));
		StandPower power = scene.goldExperience(owner, false);
		Pig pig = scene.mob(EntityType.PIG, scene.at(2, 0), false);
		// a backpack provider takes it: a lifeform still has none on any panel
		pig.addTag(CreatureScene.BACKPACK_TAG);
		scene.lifeform(power, pig);
		helper.assertTrue(!CreatureFollowerGameTests.click(owner, pig, true) && !CreatureFollowerGameTests.click(owner, pig, false)
				&& !(owner.containerMenu instanceof FollowerMenu), "CREATURE: its owner's click opened a lifeform's page");
		helper.assertTrue(!CreaturePanels.open(owner, pig) && !(owner.containerMenu instanceof FollowerMenu),
				"CREATURE: a lifeform's page opened, which its profile does not give");
		FollowerRow row = CreaturePanels.rowOf(owner, pig);
		helper.assertTrue(!row.page() && row.backpack() == 0, "CREATURE: a lifeform's row offers a page or a backpack: " + row);
		helper.assertTrue(row.age() >= 0L && row.bondLeft() > 0L
				&& row.age() + row.bondLeft() == GECreatedLifeformEffect.COUNTED_TICKS,
				"CREATURE: a lifeform's row does not show its age and how long it still counts: " + row);
		helper.assertTrue(CreaturePanels.rowsOf(owner).stream().anyMatch(listed -> listed.id().equals(pig.getUUID())),
				"CREATURE: a lifeform is not on its owner's overall panel");
		// ordered from the overall panel: a timed order, its countdown on the row
		ClFollowerPanelPacket.order(List.of(pig.getUUID()), CoreOrders.STAY.getId(), OrderParam.NONE).handle(owner);
		List<OrderView> orders = CreaturePanels.rowOf(owner, pig).orders();
		helper.assertTrue(CreatureOrders.has(pig, CoreOrders.STAY.getId()) && orders.size() == 1
				&& !orders.get(0).isUnlimited() && orders.get(0).ticksLeft() > 0,
				"CREATURE: a lifeform did not take a timed order from the overall panel: " + orders);
		helper.succeed();
	}

	@GameTest(template = "empty", batch = BATCH, timeoutTicks = 100)
	public static void aPanelsAskingIsCheckedAndAnsweredToItsPlayerAlone(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 183);
		CreatureScene.TestPlayer owner = scene.player("PanelOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("PanelStranger", scene.at(0, -4));
		CreatureScene.TestPlayer prey = scene.player("PanelPrey", scene.at(-6, 6));
		owner.recordPackets();
		stranger.recordPackets();
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(3, 0), false, false);
		List<UUID> wolfId = List.of(wolf.getUUID());
		// a stranger's asking changes nothing and tells him nothing of another's follower
		ClFollowerPanelPacket.settings(wolfId, true, FollowerMode.FIGHT).handle(stranger);
		ClFollowerPanelPacket.rows(wolfId).handle(stranger);
		ClFollowerPanelPacket.order(wolfId, CoreOrders.STAY.getId(), OrderParam.NONE).handle(stranger);
		helper.assertTrue(FollowerSettings.existing(wolf) == null && CreatureOrders.active(wolf).isEmpty(),
				"CREATURE: a stranger's panel set or ordered another's follower");
		List<TrFollowerRosterPacket> toStranger = stranger.sent(TrFollowerRosterPacket.class);
		helper.assertTrue(toStranger.size() == 3 && toStranger.stream().allMatch(answer -> answer.rows().isEmpty())
				&& toStranger.get(2).refused(), "CREATURE: a stranger was told of another's follower, or not refused");
		ClFollowerPanelPacket.open(wolf.getUUID()).handle(stranger);
		helper.assertTrue(!(stranger.containerMenu instanceof FollowerMenu) && last(stranger).refused(),
				"CREATURE: a stranger's panel opened another's follower's page");

		ClFollowerPanelPacket.settings(wolfId, true, FollowerMode.FIGHT).handle(owner);
		FollowerSettings settings = FollowerSettings.existing(wolf);
		TrFollowerRosterPacket set = last(owner);
		helper.assertTrue(settings != null && settings.follow() && settings.mode() == FollowerMode.FIGHT && !set.full()
				&& !set.refused() && set.rows().size() == 1 && set.rows().get(0).follow()
				&& set.rows().get(0).mode() == FollowerMode.FIGHT,
				"CREATURE: the owner's panel did not set his follower, or did not answer with its row: " + set);
		ClFollowerPanelPacket.order(wolfId, CoreOrders.HUNT.getId(), OrderParam.entity(prey)).handle(owner);
		TrFollowerRosterPacket hunted = last(owner);
		helper.assertTrue(CreatureOrders.has(wolf, CoreOrders.HUNT.getId()) && !hunted.refused() && hunted.rows().size() == 1
				&& hunted.rows().get(0).orders().stream().anyMatch(order -> order.id().equals(CoreOrders.HUNT.getId())),
				"CREATURE: the owner's panel could not send his follower hunting: " + hunted);
		ClFollowerPanelPacket.order(wolfId, JojoMod.resLoc("creature_test_no_such_order"), OrderParam.NONE).handle(owner);
		helper.assertTrue(last(owner).refused(), "CREATURE: an order no one registered was not refused");
		ClFollowerPanelPacket.cancel(wolfId, null).handle(owner);
		TrFollowerRosterPacket cancelled = last(owner);
		helper.assertTrue(!CreatureOrders.has(wolf, CoreOrders.HUNT.getId()) && cancelled.rows().size() == 1
				&& cancelled.rows().get(0).orders().isEmpty(), "CREATURE: the owner's panel did not cancel his orders");
		int beforeOpen = owner.sent(TrFollowerRosterPacket.class).size();
		ClFollowerPanelPacket.open(wolf.getUUID()).handle(owner);
		helper.assertTrue(owner.containerMenu instanceof FollowerMenu menu && menu.creatureUuid().equals(wolf.getUUID()),
				"CREATURE: the owner's panel did not open his follower's page");
		TrFollowerRosterPacket opened = last(owner);
		helper.assertTrue(owner.sent(TrFollowerRosterPacket.class).size() == beforeOpen + 1 && !opened.refused()
				&& opened.rows().size() == 1 && opened.rows().get(0).id().equals(wolf.getUUID()),
				"CREATURE: a page that opened was not sent its follower's row: " + opened);
		owner.closeContainer();

		// asked for, the rows are built at most once in the interval
		int before = owner.sent(TrFollowerRosterPacket.class).size();
		ClFollowerPanelPacket.list().handle(owner);
		ClFollowerPanelPacket.list().handle(owner);
		List<TrFollowerRosterPacket> answers = owner.sent(TrFollowerRosterPacket.class);
		helper.assertTrue(answers.size() == before + 1 && answers.get(before).full()
				&& answers.get(before).rows().stream().anyMatch(row -> row.id().equals(wolf.getUUID())),
				"CREATURE: a panel's asks within the interval were each answered, or not with his rows");
		helper.runAfterDelay(FollowerPanelRequests.ASK_INTERVAL, () -> {
			ClFollowerPanelPacket.list().handle(owner);
			helper.assertTrue(owner.sent(TrFollowerRosterPacket.class).size() == before + 2,
					"CREATURE: a panel's ask was not answered once its interval passed");
			helper.succeed();
		});
	}

	@GameTest(template = "empty", batch = BATCH)
	public static void thePanelsPacketsKeepEverythingOnTheWire(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 184);
		CreatureScene.TestPlayer owner = scene.player("WireOwner", scene.at(0, 0));
		CreatureScene.TestPlayer prey = scene.player("WirePrey", scene.at(-6, 6));
		Wolf wolf = scene.follower(EntityType.WOLF, owner, scene.at(2, 0), false, true);
		wolf.setCustomName(Component.literal("Rex"));
		StandPower power = scene.goldExperience(owner, false);
		Pig pig = scene.mob(EntityType.PIG, scene.at(-2, 0), false);
		scene.lifeform(power, pig);
		helper.assertTrue(CreaturePanels.setSettings(owner, List.of(wolf), true, FollowerMode.PICKUP).isOrdered()
				&& CreatureOrders.issue(owner, wolf, CoreOrders.HUNT.get(), OrderParam.entity(prey)).isOrdered()
				&& CreatureOrders.issue(owner, pig, CoreOrders.STAY.get(), OrderParam.NONE).isOrdered(),
				"CREATURE premise: could not set or order the followers");
		FollowerRow counting = CreaturePanels.rowOf(owner, pig);
		// a permanent lifeform's row, as its creator's panel is sent it (a real one needs a world 7 minutes old)
		FollowerRow permanent = new FollowerRow(UUID.randomUUID(), -1, counting.type(), null, counting.source(), 0.0F, 0.0F,
				counting.dimension(), counting.pos(), false, false, FollowerMode.IDLE, null, List.of(), List.of(), 0, false,
				GECreatedLifeformEffect.COUNTED_TICKS + 5L, -1L, true);
		List<FollowerRow> rows = List.of(CreaturePanels.rowOf(owner, wolf), counting, permanent);
		helper.assertTrue(rows.get(0).name() != null && rows.get(0).rules() != null && !rows.get(0).orders().isEmpty()
				&& rows.get(0).page() && rows.get(1).age() >= 0L && rows.get(1).bondLeft() > 0L
				&& !rows.get(1).orders().isEmpty(), "CREATURE premise: the rows lack what the wire must keep: " + rows);
		TrFollowerRosterPacket answer = new TrFollowerRosterPacket(true, rows, Component.translatable("jojo_ripples.order.refused.not_owner"),
				true);
		TrFollowerRosterPacket readAnswer = roundTrip(scene, answer::write, TrFollowerRosterPacket::new);
		helper.assertTrue(readAnswer.full() && readAnswer.refused() && readAnswer.rows().equals(rows)
				&& answer.notice().equals(readAnswer.notice()), "CREATURE: the panel's rows did not come back whole: " + readAnswer);

		List<UUID> ids = List.of(wolf.getUUID(), pig.getUUID());
		Vec3 point = scene.at(1, 3);
		for (ClFollowerPanelPacket asked : List.of(ClFollowerPanelPacket.list(), ClFollowerPanelPacket.rows(ids),
				ClFollowerPanelPacket.open(wolf.getUUID()), ClFollowerPanelPacket.settings(ids, true, FollowerMode.FIGHT),
				ClFollowerPanelPacket.settings(ids, null, null),
				ClFollowerPanelPacket.order(ids, CoreOrders.HUNT.getId(), OrderParam.entity(prey)),
				ClFollowerPanelPacket.order(ids, CoreOrders.GO_TO.getId(), OrderParam.position(scene.level.dimension(), point)),
				ClFollowerPanelPacket.cancel(ids, CoreOrders.STAY.getId()), ClFollowerPanelPacket.cancel(ids, null),
				ClFollowerPanelPacket.forget(pig.getUUID()))) {
			ClFollowerPanelPacket read = roundTrip(scene, asked::write, ClFollowerPanelPacket::new);
			helper.assertTrue(read.equals(asked), "CREATURE: a panel's ask did not come back whole: " + asked + " -> " + read);
		}
		ClFollowerPanelPacket nowhere = ClFollowerPanelPacket.order(ids, CoreOrders.GO_TO.getId(),
				OrderParam.position(scene.level.dimension(), new Vec3(Double.NaN, point.y, point.z)));
		boolean refused;
		try {
			roundTrip(scene, nowhere::write, ClFollowerPanelPacket::new);
			refused = false;
		}
		catch (DecoderException expected) {
			refused = true;
		}
		helper.assertTrue(refused, "CREATURE: a panel's order to a place that is no number was read");

		TrTargetMarksPacket marks = new TrTargetMarksPacket(new int[] { wolf.getId(), pig.getId() }, 200, CreatureOutlines.FOE_RGB);
		TrTargetMarksPacket readMarks = roundTrip(scene, marks::write, TrTargetMarksPacket::new);
		helper.assertTrue(readMarks.marks(wolf.getId()) && readMarks.marks(pig.getId()) && readMarks.entityIds().length == 2
				&& readMarks.ticks() == 200 && readMarks.rgb() == CreatureOutlines.FOE_RGB,
				"CREATURE: a player's marks did not come back whole");
		helper.succeed();
	}

	/**
	 * A record cannot be older than the world (GameTestWorldAge): in Gold Experience's permanence batch, which lets a
	 * young test world run past the counting time first.
	 */
	@GameTest(template = "empty", batch = PERMANENCE_BATCH, timeoutTicks = OLD_WORLD + GameTestWorldAge.SPARE_TICKS)
	public static void aPermanentLifeformIsViewOnlyAndLeavesThePanelWhenForgotten(GameTestHelper helper) {
		GameTestWorldAge.whenOlderThan(helper, OLD_WORLD, () -> permanentRows(helper));
	}

	private static void permanentRows(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 185);
		CreatureScene.TestPlayer owner = scene.player("PermanentOwner", scene.at(0, 0));
		owner.recordPackets();
		StandPower power = scene.goldExperience(owner, false);
		Pig old = scene.mob(EntityType.PIG, scene.at(3, 0), false);
		Cow young = scene.mob(EntityType.COW, scene.at(-3, 0), false);
		scene.lifeformCreatedAt(power, old, scene.level.getGameTime() - GECreatedLifeformEffect.COUNTED_TICKS - 1);
		scene.lifeform(power, young);
		List<FollowerRow> rows = CreaturePanels.rowsOf(owner);
		FollowerRow permanent = find(rows, old.getUUID());
		FollowerRow counting = find(rows, young.getUUID());
		// the owner: permanent, native AI, cannot be reverted, view only in the panel, can be removed from the panel
		helper.assertTrue(permanent != null && permanent.permanent() && !permanent.orderable() && permanent.offered().isEmpty()
				&& permanent.orders().isEmpty() && permanent.rules() == null && !permanent.page() && permanent.backpack() == 0
				&& permanent.bondLeft() == -1L && permanent.age() >= GECreatedLifeformEffect.COUNTED_TICKS
				&& permanent.entityId() == old.getId() && CoreBondProviders.GOLD_EXPERIENCE.equals(permanent.source()),
				"CREATURE: a permanent lifeform is not a view-only row on its creator's panel: " + permanent);
		helper.assertTrue(counting != null && !counting.permanent() && counting.orderable() && !counting.offered().isEmpty(),
				"CREATURE: a counting lifeform's row cannot be ordered: " + counting);
		helper.assertTrue(GoldExperienceLifeformRoster.revert(owner, old.getUUID()) == GoldExperienceLifeformRoster.Answer.PERMANENT
				&& old.isAlive(), "CREATURE: a permanent lifeform was reverted");
		ClFollowerPanelPacket.order(List.of(old.getUUID()), CoreOrders.STAY.getId(), OrderParam.NONE).handle(owner);
		helper.assertTrue(last(owner).refused() && CreatureOrders.active(old).isEmpty(),
				"CREATURE: a permanent lifeform took an order from the panel");
		// a counting one is not taken off: it is still his to order
		ClFollowerPanelPacket.forget(young.getUUID()).handle(owner);
		helper.assertTrue(last(owner).refused() && find(CreaturePanels.rowsOf(owner), young.getUUID()) != null,
				"CREATURE: a counting lifeform was taken off the panel");
		ClFollowerPanelPacket.forget(old.getUUID()).handle(owner);
		TrFollowerRosterPacket forgotten = last(owner);
		helper.assertTrue(!forgotten.refused() && forgotten.full() && find(forgotten.rows(), old.getUUID()) == null
				&& find(forgotten.rows(), young.getUUID()) != null,
				"CREATURE: forgetting did not answer with the list without the permanent lifeform: " + forgotten);
		helper.assertTrue(find(CreaturePanels.rowsOf(owner), old.getUUID()) == null
				&& GoldExperienceLifeformRoster.rows(owner).stream().noneMatch(row -> row.id().equals(old.getUUID())),
				"CREATURE: a forgotten lifeform is still on its creator's panel");
		helper.assertTrue(old.isAlive() && !old.isRemoved() && scene.level.getEntity(old.getUUID()) == old,
				"CREATURE: forgetting a permanent lifeform did not leave the creature as it is");
		helper.succeed();
	}

	private static FollowerRow find(List<FollowerRow> rows, UUID id) {
		return rows.stream().filter(row -> row.id().equals(id)).findFirst().orElse(null);
	}

	private static TrFollowerRosterPacket last(CreatureScene.TestPlayer player) {
		List<TrFollowerRosterPacket> answers = player.sent(TrFollowerRosterPacket.class);
		return answers.isEmpty() ? new TrFollowerRosterPacket(false, List.of(), null, false) : answers.get(answers.size() - 1);
	}

	private static <T> T roundTrip(CreatureScene scene, Consumer<RegistryFriendlyByteBuf> write,
			Function<RegistryFriendlyByteBuf, T> read) {
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(new FriendlyByteBuf(Unpooled.buffer()), scene.level.registryAccess());
		try {
			write.accept(buf);
			T value = read.apply(buf);
			scene.helper.assertTrue(buf.readableBytes() == 0, "CREATURE: a packet left bytes unread: " + value);
			return value;
		}
		finally {
			buf.release();
		}
	}
}
