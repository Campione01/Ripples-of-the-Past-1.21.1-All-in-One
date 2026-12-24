package rotp.core.gametest;

import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.api.time.EntityTimeRates;
import rotp.core.api.time.TimeEraseWitnesses;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TimeImmunitiesGameTests {
	private static final String HOLDER = "jojo_ripples.gametest.time_immunity_holder";
	private static final String ACCELERATOR = "jojo_ripples.gametest.time_immunity_accelerator";
	private static final String BYSTANDER = "jojo_ripples.gametest.time_immunity_bystander";
	private static final String SLOW_EXEMPT = "jojo_ripples.gametest.time_immunity_slow_exempt";
	private static final String ERASE_WITNESS = "jojo_ripples.gametest.time_immunity_erase_witness";
	private static final String ERASE_ATTACKER = "jojo_ripples.gametest.time_immunity_erase_attacker";
	private static final String OWN_POWER_ONLY = "jojo_ripples.gametest.time_immunity_own_power_only";
	private static final Rewinder OWN_POWER = new Rewinder(JojoMod.resLoc("gametest_own_power"), UUID.randomUUID());
	private static boolean registered;
	private static JournalEntry journal;
	/** Like {@link #journal}, but the holder's own power reaches it. */
	private static JournalEntry ownJournal;

	private TimeImmunitiesGameTests() {}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void holderSharesAcceleratorRatesAndIgnoresSlow(GameTestHelper helper) {
		register();
		FakePlayer accelerator = player(helper, "TimeAccelerator", ACCELERATOR);
		FakePlayer holder = player(helper, "TimeRateHolder", HOLDER);
		FakePlayer bystander = player(helper, "TimeRateBystander", BYSTANDER);
		try {
			for (EntityTimeRates.Channel channel : new EntityTimeRates.Channel[] {
					EntityTimeRates.Channel.BEING, EntityTimeRates.Channel.STAND_ACTIONS, EntityTimeRates.Channel.MOTION}) {
				float ownerRate = EntityTimeRates.rate(channel, accelerator);
				helper.assertTrue(ownerRate > 1.0F && EntityTimeRates.rate(channel, holder) == ownerRate,
						"The holder did not share the accelerator's rate on " + channel);
				helper.assertTrue(EntityTimeRates.rate(channel, bystander) == 0.5F,
						"The bystander's slowdown was lost on " + channel);
			}
			helper.assertTrue(!TimeImmunities.sharesAcceleration(bystander) && !TimeImmunities.exemptFromSlow(bystander),
					"The bystander has a time immunity");
			holder.removeTag(HOLDER);
			holder.addTag(BYSTANDER);
			helper.assertTrue(EntityTimeRates.rate(EntityTimeRates.Channel.BEING, holder) == 0.5F,
					"The holder's old immunity survived the rule no longer naming him");
		}
		finally {
			accelerator.discard();
			holder.discard();
			bystander.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slowImmunityDoesNotDependOnAcceleration(GameTestHelper helper) {
		register();
		FakePlayer exempt = player(helper, "TimeSlowExempt", SLOW_EXEMPT);
		FakePlayer bystander = player(helper, "TimeSlowBystander", BYSTANDER);
		try {
			helper.assertTrue(!TimeImmunities.sharesAcceleration(exempt)
							&& EntityTimeRates.rate(EntityTimeRates.Channel.BEING, exempt) == 1.0F
							&& EntityTimeRates.rate(EntityTimeRates.Channel.BEING, bystander) == 0.5F,
					"An entity with only a slowdown exemption was accelerated or slowed, or the bystander was not slowed");
		}
		finally {
			exempt.discard();
			bystander.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void rewindLeavesHolderStateAndRestoresBystander(GameTestHelper helper) {
		register();
		FakePlayer holder = player(helper, "RewindHolder", HOLDER);
		FakePlayer bystander = player(helper, "RewindBystander", BYSTANDER);
		try {
			Vec3 anchor = holder.position();
			Vec3 later = anchor.add(1, 0, 0);
			long rewindPoint = helper.getLevel().getGameTime();
			for (FakePlayer entity : new FakePlayer[] {holder, bystander}) {
				entity.setPos(later.x, later.y, later.z);
				entity.setHealth(7.0F);
				entity.getInventory().setItem(0, new ItemStack(Items.DIAMOND));
				entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100));
				restorePlayer(entity, anchor, rewindPoint);
			}
			helper.assertTrue(holder.position().equals(later)
							&& holder.getHealth() == 7.0F
							&& holder.getInventory().getItem(0).is(Items.DIAMOND)
							&& holder.hasEffect(MobEffects.MOVEMENT_SPEED),
					"The rewind put back some of the exempt holder's state");
			helper.assertTrue(bystander.position().equals(anchor)
							&& bystander.getHealth() == 20.0F
							&& bystander.getInventory().getItem(0).isEmpty()
							&& !bystander.hasEffect(MobEffects.MOVEMENT_SPEED),
					"The rewind left some of the bystander's state");
		}
		finally {
			holder.discard();
			bystander.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void rewindPreservesEntityRecordsWrittenAfterPoint(GameTestHelper helper) {
		register();
		ServerLevel level = helper.getLevel();
		long rewindPoint = level.getGameTime();
		FakePlayer overwritten = player(helper, "RewindRecorded", BYSTANDER);
		UUID entityId = overwritten.getUUID();
		journal = new JournalEntry(level, entityId, null, rewindPoint + 1);
		try {
			helper.assertTrue(level.getEntity(entityId) == null, "The recorded entity was unexpectedly still loaded");
			helper.assertTrue(TimeImmunities.exemptFromRewind(level, entityId, rewindPoint)
							&& TimeImmunities.exemptFromRewind(overwritten, rewindPoint),
					"The rewind would recreate the recorded entity or overwrite its current state");
			helper.assertTrue(!TimeImmunities.exemptFromRewind(level, UUID.randomUUID(), rewindPoint)
							&& !TimeImmunities.exemptFromRewind(level, entityId, rewindPoint + 1),
					"The entity exclusion ignored the entity ID or the exact rewind point");
		}
		finally {
			journal = null;
			overwritten.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void rewindPreservesBlocksChangedAfterPoint(GameTestHelper helper) {
		register();
		ServerLevel level = helper.getLevel();
		long rewindPoint = level.getGameTime();
		BlockPos changed = new BlockPos(1, 1, 1);
		BlockPos ordinary = new BlockPos(2, 1, 1);
		journal = new JournalEntry(level, null, helper.absolutePos(changed), rewindPoint + 1);
		try {
			helper.setBlock(changed, Blocks.GOLD_BLOCK);
			helper.setBlock(ordinary, Blocks.GOLD_BLOCK);
			for (BlockPos pos : new BlockPos[] {changed, ordinary}) {
				if (!TimeImmunities.exemptFromRewind(level, helper.absolutePos(pos), rewindPoint)) {
					helper.setBlock(pos, Blocks.STONE);
				}
			}
			helper.assertTrue(helper.getBlockState(changed).is(Blocks.GOLD_BLOCK)
							&& helper.getBlockState(ordinary).is(Blocks.STONE),
					"The rewind failed to preserve a changed block or excluded an ordinary block");
			helper.assertTrue(!TimeImmunities.exemptFromRewind(level, helper.absolutePos(changed), rewindPoint + 1),
					"The block exclusion ignored the exact rewind point");
		}
		finally {
			journal = null;
		}
		helper.succeed();
	}

	// A rule may let one power reach what it keeps from all others. Who does not say who it is counts as one of the others.
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void aRuleAnswersEachPowerByItself(GameTestHelper helper) {
		register();
		ServerLevel level = helper.getLevel();
		long point = level.getGameTime();
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		UUID absent = UUID.randomUUID();
		Rewinder foreign = new Rewinder(JojoMod.resLoc("gametest_foreign_power"), OWN_POWER.user());
		FakePlayer holder = player(helper, "OwnPowerOnly", OWN_POWER_ONLY);
		ownJournal = new JournalEntry(level, absent, pos, point + 1);
		try {
			helper.assertTrue(TimeImmunities.exemptFromRewind(holder, point, foreign)
							&& TimeImmunities.exemptFromRewind(level, absent, point, foreign)
							&& TimeImmunities.exemptFromRewind(level, pos, point, foreign),
					"The rules did not keep somebody, somebody absent or a block from a foreign power");
			helper.assertTrue(TimeImmunities.exemptFromRewind(holder, point)
							&& TimeImmunities.exemptFromRewind(level, absent, point)
							&& TimeImmunities.exemptFromRewind(level, pos, point),
					"A rewind that does not say who it is was not taken for a foreign power");
			helper.assertTrue(!TimeImmunities.exemptFromRewind(holder, point, OWN_POWER)
							&& !TimeImmunities.exemptFromRewind(level, absent, point, OWN_POWER)
							&& !TimeImmunities.exemptFromRewind(level, pos, point, OWN_POWER),
					"The own power did not reach what the rules keep from foreign ones only");
		}
		finally {
			ownJournal = null;
			holder.discard();
		}
		helper.succeed();
	}

	@GameTest(template = "empty", timeoutTicks = 20)
	public static void eraseWitnessCanActWithoutImplyingOtherAnswers(GameTestHelper helper) {
		register();
		FakePlayer attacker = player(helper, "EraseAttacker", ERASE_ATTACKER);
		FakePlayer witness = player(helper, "EraseWitness", ERASE_WITNESS);
		FakePlayer eraser = player(helper, "EraseSubject", BYSTANDER);
		try {
			helper.assertTrue(TimeEraseWitnesses.actsFreely(attacker, eraser)
							&& !TimeEraseWitnesses.seesEraser(attacker, eraser)
							&& !TimeEraseWitnesses.keepsPlace(attacker, eraser),
					"The rule that only lets a witness hit the eraser did not answer independently");
			helper.assertTrue(!TimeEraseWitnesses.actsFreely(witness, eraser)
							&& TimeEraseWitnesses.seesEraser(witness, eraser)
							&& TimeEraseWitnesses.keepsPlace(witness, eraser),
					"Seeing the eraser and keeping one's place implied the ability to hit the eraser");
		}
		finally {
			attacker.discard();
			witness.discard();
			eraser.discard();
		}
		helper.succeed();
	}

	private static synchronized void register() {
		if (registered) {
			return;
		}
		var owner = JojoMod.resLoc("gametest_time_immunities");
		TimeImmunities.register(owner, (entity, question, rewindPoint) -> switch (question) {
			case SHARES_ACCELERATION, EXEMPT_FROM_REWIND -> tagged(entity, HOLDER);
			case EXEMPT_FROM_SLOW -> tagged(entity, HOLDER) || tagged(entity, SLOW_EXEMPT);
		});
		TimeImmunities.registerRewindEntities(owner, (level, entityId, rewindPoint) ->
				journal != null && journal.level() == level && entityId.equals(journal.entityId())
						&& journal.changedAt() > rewindPoint);
		TimeImmunities.registerRewindBlocks(owner, (level, pos, rewindPoint) ->
				journal != null && journal.level() == level && pos.equals(journal.pos())
						&& journal.changedAt() > rewindPoint);
		var ownPowerOnly = JojoMod.resLoc("gametest_time_immunities_own_power");
		TimeImmunities.register(ownPowerOnly, (entity, question, rewindPoint, rewinder) ->
				question == TimeImmunities.Question.EXEMPT_FROM_REWIND && tagged(entity, OWN_POWER_ONLY)
						&& !rewinder.equals(OWN_POWER));
		TimeImmunities.registerRewindEntities(ownPowerOnly, (level, entityId, rewindPoint, rewinder) ->
				ownJournal != null && entityId.equals(ownJournal.entityId()) && !rewinder.equals(OWN_POWER));
		TimeImmunities.registerRewindBlocks(ownPowerOnly, (level, pos, rewindPoint, rewinder) ->
				ownJournal != null && level == ownJournal.level() && pos.equals(ownJournal.pos())
						&& !rewinder.equals(OWN_POWER));
		EntityTimeRates.register(owner, (entity, channel) -> {
			if (!tagged(entity, ACCELERATOR) && !TimeImmunities.sharesAcceleration(entity)) {
				return EntityTimeRates.NO_RATE;
			}
			return switch (channel) {
				case BEING -> 3.0F;
				case STAND_ACTIONS -> 4.0F;
				case MOTION -> 5.0F;
				case ENTITY_TICK -> EntityTimeRates.NO_RATE;
			};
		});
		EntityTimeRates.register(JojoMod.resLoc("gametest_time_slow"), (entity, channel) -> {
			if (channel != EntityTimeRates.Channel.ENTITY_TICK
					&& (tagged(entity, HOLDER) || tagged(entity, BYSTANDER) || tagged(entity, SLOW_EXEMPT))
					&& !TimeImmunities.exemptFromSlow(entity)) {
				return 0.5F;
			}
			return EntityTimeRates.NO_RATE;
		});
		TimeEraseWitnesses.register(owner, (witness, eraser, question) -> tagged(witness, ERASE_WITNESS));
		TimeEraseWitnesses.register(JojoMod.resLoc("gametest_time_erase_attack"),
				(witness, eraser, question) -> tagged(witness, ERASE_ATTACKER), TimeEraseWitnesses.Question.ACTS_FREELY);
		registered = true;
	}

	private static boolean tagged(Entity entity, String tag) {
		return entity.getTags().contains(tag);
	}

	private static FakePlayer player(GameTestHelper helper, String name, String tag) {
		FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
		Vec3 position = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1)));
		player.setPos(position.x, position.y, position.z);
		player.addTag(tag);
		return player;
	}

	private static void restorePlayer(FakePlayer entity, Vec3 position, long rewindPoint) {
		if (!TimeImmunities.exemptFromRewind(entity, rewindPoint)) {
			entity.setPos(position.x, position.y, position.z);
			entity.setHealth(20.0F);
			entity.getInventory().setItem(0, ItemStack.EMPTY);
			entity.removeEffect(MobEffects.MOVEMENT_SPEED);
		}
	}

	private record JournalEntry(ServerLevel level, UUID entityId, BlockPos pos, long changedAt) {}
}
