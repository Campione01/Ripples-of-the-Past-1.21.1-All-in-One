package rotp.core.gametest;

import java.util.List;

import rotp.core.api.RotpAddonApi;
import rotp.core.api.creature.CoreOrders;
import rotp.core.api.creature.CreatureOrderType;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.api.creature.CreatureSquads;
import rotp.core.api.creature.OrderResult;
import rotp.core.api.creature.OrderView;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.goldexperience.GoldExperienceCommandLifeformAbility;
import rotp.core.network.s2c.TrCreatureSquadPacket;
import rotp.core.powersystem.ability.Ability;
import rotp.core.powersystem.standpower.StandPower;
import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The Order ability (指令, design §4.4): an aim at a creature of his picks it into his squad or out of it; at another
 * being the squad attacks it, or guards it when it is his or a friend; at a block the squad goes there. The client says
 * only what it aims at, which the server keeps to what it could be aiming at; the squad holds as many as the profile
 * orders at once and drops the members that are gone.
 */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CreatureSquadGameTests {
	private static final String BATCH = "jojo_ripples_creature_follower";

	private CreatureSquadGameTests() {}

	@GameTest(template = "empty", batch = BATCH)
	public static void theOrderAbilityPicksASquadAndOrdersItWhereItAims(GameTestHelper helper) {
		CreatureScene scene = CreatureScene.open(helper, 186);
		helper.assertTrue(RotpAddonApi.supportsFeature(RotpAddonApi.FEATURE_CREATURE_PANELS_V1),
				"CREATURE: the core does not tell add-ons it has follower panels and squads");
		CreatureScene.TestPlayer owner = scene.player("SquadOwner", scene.at(0, 0));
		CreatureScene.TestPlayer stranger = scene.player("SquadStranger", scene.at(0, -6));
		owner.recordPackets();
		StandPower power = scene.goldExperience(owner, false);
		Ability order = power.getMoveset().abilities.values().stream()
				.filter(GoldExperienceCommandLifeformAbility.class::isInstance).findFirst().orElse(null);
		helper.assertTrue(order != null && order.isAbilityUnlocked(power),
				"CREATURE: Gold Experience has no Order ability unlocked with Create Lifeform");
		Wolf first = scene.tamed(EntityType.WOLF, owner, scene.at(2, 0), false);
		Wolf second = scene.tamed(EntityType.WOLF, owner, scene.at(-2, 0), false);
		Wolf strangers = scene.tamed(EntityType.WOLF, stranger, scene.at(0, -4), false);
		// his, but no profile of his takes it: a friend of his squad's
		Cat cat = scene.tamed(EntityType.CAT, owner, scene.at(-4, 3), false);
		cat.removeTag(CreatureScene.TEST_TAG);
		Zombie zombie = scene.mob(EntityType.ZOMBIE, scene.at(6, 6), false);

		HitResult nothing = BlockHitResult.miss(owner.getEyePosition(), Direction.UP, owner.blockPosition());
		helper.assertTrue(!CreatureSquads.aim(owner, nothing) && !CreatureSquads.aim(owner, new EntityHitResult(zombie)),
				"CREATURE: an aim did something with no squad (his client opens the panel then)");
		helper.assertTrue(!CreatureSquads.aim(owner, new EntityHitResult(strangers)) && CreatureSquads.members(owner).isEmpty()
				&& CreatureOrders.active(strangers).isEmpty(), "CREATURE: another's creature joined a player's squad");

		// through the ability, as his client sends its aim
		press(scene, order, owner, new EntityHitResult(first));
		helper.assertTrue(CreatureSquads.members(owner).equals(List.of(first)) && owner.lastToldKey(CreatureSquads.ADDED)
				&& lastSquad(owner).has(first.getId()), "CREATURE: the Order ability did not pick his creature into the squad");
		CreatureSquads.aim(owner, new EntityHitResult(second));
		CreatureSquads.aim(owner, new EntityHitResult(first));
		helper.assertTrue(CreatureSquads.members(owner).equals(List.of(second)) && owner.lastToldKey(CreatureSquads.REMOVED)
				&& !lastSquad(owner).has(first.getId()), "CREATURE: an aim at a squad member did not take it out");
		CreatureSquads.aim(owner, new EntityHitResult(first));
		List<Mob> squad = List.of(second, first);
		helper.assertTrue(CreatureSquads.members(owner).equals(squad), "CREATURE premise: the squad is not the two wolves");

		press(scene, order, owner, new EntityHitResult(zombie));
		helper.assertTrue(squad.stream().allMatch(wolf -> ordered(wolf, CoreOrders.ATTACK.get(), zombie)),
				"CREATURE: the squad did not attack the being aimed at");
		helper.assertTrue(owner.lastToldKey(CreatureSquads.ADDED), "CREATURE: an order the squad took was announced");
		CreatureSquads.aim(owner, new EntityHitResult(cat));
		helper.assertTrue(squad.stream().allMatch(wolf -> ordered(wolf, CoreOrders.GUARD.get(), cat)),
				"CREATURE: the squad did not guard his creature aimed at");
		BlockPos floor = scene.blockAt(3, 3).below();
		press(scene, order, owner, new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false));
		Vec3 there = Vec3.atCenterOf(floor.above());
		helper.assertTrue(squad.stream().allMatch(wolf -> CreatureOrders.active(wolf).stream()
				.anyMatch(view -> view.id().equals(CoreOrders.GO_TO.getId()) && there.equals(view.param().position()))),
				"CREATURE: the squad did not go to the block aimed at");

		// a member gone leaves the squad
		second.discard();
		CreatureSquads.aim(owner, new EntityHitResult(zombie));
		helper.assertTrue(CreatureSquads.members(owner).equals(List.of(first)) && !lastSquad(owner).has(second.getId())
				&& lastSquad(owner).has(first.getId()), "CREATURE: a squad kept a member that is gone");

		// what his client cannot be aiming at is a miss
		// past the reach, in a chunk that runs: only the reach keeps it out
		BlockPos far = scene.blockAt(0, 0).offset(0, 0, (int) CreatureSquads.REACH + 12);
		new GameTestChunkTickets(helper).holdChunk(new ChunkPos(far));
		helper.assertTrue(readAim(scene, owner, new BlockHitResult(Vec3.atCenterOf(far), Direction.UP, far, false))
				.getType() == HitResult.Type.MISS, "CREATURE: an aim at a block beyond the reach was taken");
		RegistryFriendlyByteBuf truncated = buf(scene);
		try {
			truncated.writeByte(1);
			helper.assertTrue(GoldExperienceCommandLifeformAbility.readAim(truncated, owner).getType() == HitResult.Type.MISS,
					"CREATURE: a malformed aim was taken");
		}
		finally {
			truncated.release();
		}

		// a squad holds as many as its profile orders at once (the limited profile: 4)
		CreatureSquads.clear(owner);
		for (int i = 0; i < 5; i++) {
			Wolf limited = scene.tamed(EntityType.WOLF, owner, scene.at(-6 + i * 2, -2), false);
			limited.removeTag(CreatureScene.TEST_TAG);
			limited.addTag(CreatureScene.LIMITED_TAG);
			boolean joined = CreatureSquads.toggle(owner, limited);
			helper.assertTrue(joined == (i < 4), "CREATURE: the " + (i + 1) + "th limited wolf " + (joined ? "joined" : "did not join")
					+ " a squad of " + CreatureSquads.members(owner).size());
		}
		helper.assertTrue(owner.lastToldKey(OrderResult.REFUSAL_PREFIX + CreatureOrders.REFUSED_TOO_MANY)
				&& CreatureSquads.members(owner).size() == 4, "CREATURE: a full squad was not refused another");

		TrCreatureSquadPacket sent = new TrCreatureSquadPacket(new int[] { first.getId(), zombie.getId() });
		RegistryFriendlyByteBuf wire = buf(scene);
		try {
			sent.write(wire);
			TrCreatureSquadPacket read = new TrCreatureSquadPacket(wire);
			helper.assertTrue(read.has(first.getId()) && read.has(zombie.getId()) && read.entityIds().length == 2
					&& wire.readableBytes() == 0, "CREATURE: a squad did not come back whole from the wire");
		}
		finally {
			wire.release();
		}
		helper.succeed();
	}

	private static boolean ordered(Mob creature, CreatureOrderType type, Entity target) {
		for (OrderView view : CreatureOrders.active(creature)) {
			if (view.id().equals(type.id()) && target.getUUID().equals(view.param().entityId())) {
				return true;
			}
		}
		return false;
	}

	// a press of the ability on the server, with the aim his client would send
	private static void press(CreatureScene scene, Ability order, CreatureScene.TestPlayer player, HitResult aim) {
		RegistryFriendlyByteBuf buf = buf(scene);
		try {
			GoldExperienceCommandLifeformAbility.writeAim(buf, aim);
			order.onClick(scene.level, player, buf);
		}
		finally {
			buf.release();
		}
	}

	private static HitResult readAim(CreatureScene scene, CreatureScene.TestPlayer player, HitResult aim) {
		RegistryFriendlyByteBuf buf = buf(scene);
		try {
			GoldExperienceCommandLifeformAbility.writeAim(buf, aim);
			return GoldExperienceCommandLifeformAbility.readAim(buf, player);
		}
		finally {
			buf.release();
		}
	}

	private static TrCreatureSquadPacket lastSquad(CreatureScene.TestPlayer player) {
		List<TrCreatureSquadPacket> sent = player.sent(TrCreatureSquadPacket.class);
		return sent.isEmpty() ? new TrCreatureSquadPacket(new int[0]) : sent.get(sent.size() - 1);
	}

	private static RegistryFriendlyByteBuf buf(CreatureScene scene) {
		return new RegistryFriendlyByteBuf(new FriendlyByteBuf(Unpooled.buffer()), scene.level.registryAccess());
	}
}
