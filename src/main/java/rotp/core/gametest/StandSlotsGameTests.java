package rotp.core.gametest;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.StandPowerTransitions.Status;
import rotp.core.api.stand.StandPowerTransitions.TransitionContext;
import rotp.core.api.stand.StandProgression;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.init.ModEntityAttributes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.slots.StandSlotScope;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.powersystem.standpower.type.StandTypePersistentData;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Extra Stand slots (StandSlots): opt-in per mob host, slot 0 untouched, one progression and one Stand identity per host. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandSlotsGameTests {
	private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("rotp_test", "stand_slots");
	private static final ResourceLocation OTHER_OWNER = ResourceLocation.fromNamespaceAndPath("rotp_test", "other_slots");
	private static final TransitionContext CONTEXT = new TransitionContext(OWNER, null);

	private StandSlotsGameTests() {}

	/** No entity has extra slots unless an add-on enables them: the API answers slot 0 alone and attaches nothing. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotsDisabledByDefault(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		try {
			StandPower base = PowerClass.STAND.attachGet(host);
			give(helper, base, ModStands.STAR_PLATINUM.get());
			helper.assertTrue(StandSlots.extraSlots(host) == 0 && StandSlots.power(host, 1) == null
					&& StandSlots.powers(host).equals(List.of(base)) && StandSlots.freeSlot(host).isEmpty()
					&& !host.hasData(ModDataAttachmentTypes.STAND_SLOTS.get()),
					"A mob no add-on enabled has extra slots: " + StandSlots.extraSlots(host));
			helper.assertTrue(PowerClass.STAND.get(host) == base && StandSlots.power(host, 0) == base
					&& StandSlots.slotOf(base) == 0, "The ordinary Stand power is not slot 0");
			helper.assertTrue(!StandSlots.summon(host, 1) && !StandSlots.disable(host, OWNER) && !StandSlots.holdsExtraStand(host)
					&& !host.hasData(ModDataAttachmentTypes.STAND_SLOTS.get()), "The slot API changed a mob never enabled");
			helper.succeed();
		}
		finally {
			host.discard();
		}
	}

	/** v1 hosts are mobs only: a player (a fake one, a mock one) is refused and keeps one Stand. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotsRefusePlayers(GameTestHelper helper) {
		FakePlayer fake = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "SlotsRefused"));
		Player mock = GameTestPlayers.makeServerMockPlayer(helper, GameType.SURVIVAL);
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		try {
			helper.assertTrue(!StandSlots.enable(fake, OWNER, 2) && !StandSlots.enable(mock, OWNER, 2),
					"A player was given extra Stand slots");
			helper.assertTrue(StandSlots.extraSlots(fake) == 0 && StandSlots.extraSlots(mock) == 0
					&& !fake.hasData(ModDataAttachmentTypes.STAND_SLOTS.get()) && !mock.hasData(ModDataAttachmentTypes.STAND_SLOTS.get()),
					"A refused player still has slot data");
			helper.assertTrue(StandSlots.enable(host, OWNER, 2) && StandSlots.extraSlots(host) == 2,
					"control: a mob could not be given extra slots");
			helper.succeed();
		}
		finally {
			fake.discard();
			mock.discard();
			host.discard();
		}
	}

	/** The slots' owner alone changes or removes them; 1 to 7; never fewer than the highest one holding a Stand. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotEnableRules(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		try {
			helper.assertTrue(!StandSlots.enable(host, OWNER, 0) && !StandSlots.enable(host, OWNER, StandSlots.MAX_EXTRA_SLOTS + 1),
					"A slot count out of 1..7 was taken");
			helper.assertTrue(StandSlots.enable(host, OWNER, 3) && !StandSlots.enable(host, OTHER_OWNER, 2),
					"Another add-on changed the slots");
			give(helper, StandSlots.power(host, 3), ModStands.STAR_PLATINUM.get());
			helper.assertTrue(!StandSlots.enable(host, OWNER, 2) && StandSlots.extraSlots(host) == 3,
					"The slots shrank under a Stand");
			helper.assertTrue(StandSlots.enable(host, OWNER, 4) && StandSlots.extraSlots(host) == 4
					&& StandSlots.power(host, 3).getPowerType() == ModStands.STAR_PLATINUM.get(), "Growing the slots lost a Stand");
			helper.assertTrue(!StandSlots.disable(host, OTHER_OWNER) && !StandSlots.disable(host, OWNER),
					"The slots were taken away from under a Stand, or by another add-on");
			helper.assertTrue(StandSlots.freeSlot(host).orElse(-1) == 1, "The first free slot is not slot 1");
			helper.assertTrue(StandPowerTransitions.clear(StandSlots.power(host, 3), CONTEXT).applied()
					&& StandSlots.disable(host, OWNER) && StandSlots.extraSlots(host) == 0
					&& !host.hasData(ModDataAttachmentTypes.STAND_SLOTS.get()), "Empty slots were not taken away");
			helper.succeed();
		}
		finally {
			host.discard();
		}
	}

	/** The slots, their owner and their Stands are saved with the host and loaded back; slot 0 is as it was. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotsPersist(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		Zombie loaded = EntityType.ZOMBIE.create(helper.getLevel());
		try {
			give(helper, PowerClass.STAND.attachGet(host), ModStands.MAGICIANS_RED.get());
			helper.assertTrue(StandSlots.enable(host, OWNER, 2), "Could not enable the slots");
			StandPower slot = StandSlots.power(host, 1);
			give(helper, slot, ModStands.STAR_PLATINUM.get());
			slot.getCurTypeData().setExp(37, slot);

			CompoundTag saved = host.saveWithoutId(new CompoundTag());
			loaded.load(saved);
			StandPower loadedSlot = StandSlots.power(loaded, 1);
			helper.assertTrue(StandSlots.extraSlots(loaded) == 2 && loadedSlot != null
					&& loadedSlot.getPowerType() == ModStands.STAR_PLATINUM.get()
					&& StandSlots.power(loaded, 2).getStandInstance().isEmpty(), "The slots did not load back as saved");
			helper.assertTrue(StandPower.get(loaded).getPowerType() == ModStands.MAGICIANS_RED.get(),
					"Slot 0 did not load back as saved");
			helper.assertTrue(!StandSlots.enable(loaded, OTHER_OWNER, 1), "The slots' owner was not saved");
			StandTypePersistentData data = loadedSlot.getCurTypeData();
			helper.assertTrue(data != null && data.getExp() == 37
					&& StandProgression.peek(StandPower.get(loaded), ModStands.STAR_PLATINUM.getId()).orElseThrow().getFloat("exp") == 37,
					"The slot's growth did not load back in the host's one progression");
			helper.succeed();
		}
		finally {
			host.discard();
			if (loaded != null) {
				loaded.discard();
			}
		}
	}

	/** A Stand in an extra slot leaves the host's ordinary Stand power and its STAND_* attributes as they were. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotZeroUntouched(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		try {
			StandPower base = PowerClass.STAND.attachGet(host);
			StandType own = ModStands.MAGICIANS_RED.get();
			StandType lent = ModStands.STAR_PLATINUM.get();
			helper.assertTrue(own.getStandStats().power() != lent.getStandStats().power(),
					"fixture: the two Stands have the same strength");
			give(helper, base, own);
			double strength = host.getAttributeValue(ModEntityAttributes.STAND_STRENGTH);
			helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
			StandPower slot = StandSlots.power(host, 1);
			give(helper, slot, lent);
			slot.setResolveLevel(3);
			helper.assertTrue(StandPower.get(host) == base && base.getPowerType() == own && slot != base,
					"A slot Stand took slot 0's place");
			helper.assertTrue(host.getAttributeValue(ModEntityAttributes.STAND_STRENGTH) == strength,
					"A slot Stand changed its host's Stand strength: " + strength + " -> "
							+ host.getAttributeValue(ModEntityAttributes.STAND_STRENGTH));
			helper.succeed();
		}
		finally {
			host.discard();
		}
	}

	/** Inside a slot's work PowerClass.STAND answers that slot for its host only; nesting and a throw leave no trace. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void scopeAnswersSlot(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		Zombie other = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 1);
		try {
			StandPower base = PowerClass.STAND.attachGet(host);
			StandPower otherBase = PowerClass.STAND.attachGet(other);
			helper.assertTrue(StandSlots.enable(host, OWNER, 2), "Could not enable the slots");
			StandPower first = StandSlots.power(host, 1);
			StandPower second = StandSlots.power(host, 2);
			StandSlots.inSlot(host, 1, () -> {
				helper.assertTrue(PowerClass.STAND.get(host) == first && PowerClass.STAND.attachGet(host) == first
						&& PowerClass.STAND.getOptional(host).orElse(null) == first && StandPower.get(host) == first,
						"Inside slot 1 the host's Stand power is not slot 1");
				helper.assertTrue(PowerClass.STAND.get(other) == otherBase, "A slot scope changed another entity's power");
				StandSlots.inSlot(host, 2, () -> {
					helper.assertTrue(StandPower.get(host) == second, "Inside slot 2 within slot 1 the power is not slot 2");
					return null;
				});
				StandSlots.inSlot(host, 0, () -> {
					helper.assertTrue(StandPower.get(host) == base, "Slot 0 within slot 1 is not the ordinary power");
					return null;
				});
				helper.assertTrue(StandPower.get(host) == first, "After a nested slot the power is not slot 1 again");
				return null;
			});
			helper.assertTrue(StandPower.get(host) == base, "Outside any slot the power is not slot 0");
			try {
				StandSlots.inSlot(host, 1, () -> {
					throw new IllegalStateException("thrown inside the slot on purpose");
				});
			}
			catch (IllegalStateException expected) {}
			helper.assertTrue(StandPower.get(host) == base && StandSlotScope.isEmpty(), "A throw left the slot scope open");
			helper.succeed();
		}
		finally {
			host.discard();
			other.discard();
		}
	}

	/** All slots of a host, slot 0 included, keep one progression, so no two of them may hold the same Stand identity. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void noDuplicateIdentity(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		try {
			StandPower base = PowerClass.STAND.attachGet(host);
			StandType sp = ModStands.STAR_PLATINUM.get();
			StandType mr = ModStands.MAGICIANS_RED.get();
			give(helper, base, sp);
			helper.assertTrue(StandSlots.enable(host, OWNER, 2), "Could not enable the slots");
			StandPower first = StandSlots.power(host, 1);
			StandPower second = StandSlots.power(host, 2);
			helper.assertTrue(StandPowerTransitions.insert(first, new StandInstance(sp)).status() == Status.INVALID_REPLACEMENT,
					"Slot 1 took slot 0's Stand");
			give(helper, first, mr);
			helper.assertTrue(StandPowerTransitions.insert(second, new StandInstance(mr)).status() == Status.INVALID_REPLACEMENT,
					"Slot 2 took slot 1's Stand");
			helper.assertTrue(StandPowerTransitions.replace(first, mr.getId(), new StandInstance(sp), CONTEXT).status()
					== Status.INVALID_REPLACEMENT, "Slot 1 changed into slot 0's Stand");
			helper.assertTrue(StandPowerTransitions.extract(base, sp.getId()).applied(), "Could not take slot 0's Stand out");
			helper.assertTrue(StandPowerTransitions.insert(base, new StandInstance(mr)).status() == Status.INVALID_REPLACEMENT,
					"Slot 0 took slot 1's Stand");
			helper.assertTrue(StandPowerTransitions.insert(base, new StandInstance(sp)).applied(), "control: slot 0 refused its own Stand");
			helper.succeed();
		}
		finally {
			host.discard();
		}
	}

	/** A full reset clears a host's whole progression, so an extra slot may not run one. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void noFullResetOnSlot(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		try {
			helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
			StandPower slot = StandSlots.power(host, 1);
			StandType sp = ModStands.STAR_PLATINUM.get();
			give(helper, slot, sp);
			slot.getCurTypeData().setExp(37, slot);
			helper.assertTrue(StandPowerTransitions.fullReset(slot, CONTEXT).status() == Status.VETOED,
					"A full reset ran on an extra slot");
			helper.assertTrue(slot.getPowerType() == sp
					&& StandProgression.peek(StandPower.get(host), sp.getId()).orElseThrow().getFloat("exp") == 37,
					"A refused full reset still changed the slot or the host's progression");
			helper.succeed();
		}
		finally {
			host.discard();
		}
	}

	/** Growth made in one slot stays the host's: cleared and put in another slot, the Stand has it. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void sharedProgression(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		try {
			helper.assertTrue(StandSlots.enable(host, OWNER, 2), "Could not enable the slots");
			StandType sp = ModStands.STAR_PLATINUM.get();
			StandPower first = StandSlots.power(host, 1);
			StandPower second = StandSlots.power(host, 2);
			give(helper, first, sp);
			first.getCurTypeData().setExp(37, first);
			helper.assertTrue(StandPowerTransitions.clear(first, CONTEXT).applied(), "Could not clear slot 1");
			give(helper, second, sp);
			helper.assertTrue(second.getCurTypeData().getExp() == 37, "The Stand lost its growth between slots: "
					+ second.getCurTypeData().getExp());
			helper.assertTrue(StandProgression.peek(StandPower.get(host), sp.getId()).orElseThrow().getFloat("exp") == 37,
					"Slot 0 does not see the growth made in an extra slot");
			helper.succeed();
		}
		finally {
			host.discard();
		}
	}

	static void give(GameTestHelper helper, StandPower power, StandType type) {
		StandPowerTransitions.Result result = StandPowerTransitions.insert(power, new StandInstance(type));
		helper.assertTrue(result.applied(), "setup: could not give " + type.getId() + ": " + result.status());
	}
}
