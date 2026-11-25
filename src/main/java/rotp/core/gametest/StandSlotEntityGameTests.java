package rotp.core.gametest;

import java.util.Optional;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.api.stand.StandSlots;
import rotp.core.core.JojoMod;
import rotp.core.impl.stands.silverchariot.SCRapierEntity;
import rotp.core.init.power.ModStands;
import rotp.core.network.s2c.TrStandSlotPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandStats;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.slots.StandSlotScope;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The Stand entity of an extra slot (StandSlots): its own summon, its slot, its own stats, its host's damage. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandSlotEntityGameTests {
	private static final ResourceLocation OWNER = ResourceLocation.fromNamespaceAndPath("rotp_test", "stand_slot_entities");

	private StandSlotEntityGameTests() {}

	/** A slot's Stand is summoned and put away by itself, as that slot's, next to slot 0's own Stand. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotSummonAndLink(GameTestHelper helper) {
		Zombie host = host(helper);
		try {
			StandPower base = PowerClass.STAND.attachGet(host);
			StandSlotsGameTests.give(helper, base, ModStands.STAR_PLATINUM.get());
			helper.assertTrue(StandSlots.enable(host, OWNER, 2), "Could not enable the slots");
			StandPower slot = StandSlots.power(host, 1);
			StandSlotsGameTests.give(helper, slot, ModStands.MAGICIANS_RED.get());
			helper.assertTrue(!StandSlots.summon(host, 2), "An empty slot summoned something");
			helper.assertTrue(StandSlots.summon(host, 0) && StandSlots.summon(host, 1), "Could not summon slot 0 and slot 1");
			StandEntity own = base.getSummonedStandEntity();
			StandEntity lent = slot.getSummonedStandEntity();
			helper.assertTrue(own != null && lent != null && own != lent && own.isAddedToLevel() && lent.isAddedToLevel(),
					"Slot 0's and slot 1's Stands are not two Stands in the level");
			helper.assertTrue(lent.getStandSlot() == 1 && lent.getUser() == host && lent.getUserPower() == slot
					&& ModStands.MAGICIANS_RED.getId().equals(lent.getStandType()), "Slot 1's Stand is not slot 1's");
			helper.assertTrue(own.getStandSlot() == 0 && own.getUserPower() == base && own.getSlotPower() == null,
					"Slot 0's Stand changed");
			StandSlots.unsummon(host, 1);
			helper.assertTrue(!slot.isSummoned() && lent.isRemoved() && base.getSummonedStandEntity() == own && !own.isRemoved(),
					"Putting slot 1's Stand away touched slot 0's");
			helper.succeed();
		}
		finally {
			StandSlots.unsummonAll(host);
			host.discard();
		}
	}

	/** A slot Stand's own code runs as its slot: its user's Stand power is the slot's there. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotStandRunsInItsSlot(GameTestHelper helper) {
		Zombie host = host(helper);
		try {
			StandPower base = PowerClass.STAND.attachGet(host);
			StandSlotsGameTests.give(helper, base, ModStands.STAR_PLATINUM.get());
			helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
			StandPower slot = StandSlots.power(host, 1);
			StandSlotsGameTests.give(helper, slot, ModStands.MAGICIANS_RED.get());
			helper.assertTrue(StandSlots.summon(host, 0) && StandSlots.summon(host, 1), "Could not summon the Stands");
			StandEntity lent = slot.getSummonedStandEntity();
			StandEntity own = base.getSummonedStandEntity();
			StandPower[] seen = new StandPower[2];
			StandSlotScope.runForEntity(lent, () -> seen[0] = StandPower.get(host));
			StandSlotScope.runForEntity(own, () -> seen[1] = StandPower.get(host));
			helper.assertTrue(seen[0] == slot && seen[1] == base && StandPower.get(host) == base,
					"A Stand's own code did not see its own slot: slot 1's saw " + seen[0] + ", slot 0's saw " + seen[1]);
			StandPower[] hurtSaw = new StandPower[1];
			Consumer<LivingIncomingDamageEvent> listener = event -> {
				if (event.getEntity() == lent) {
					hurtSaw[0] = StandPower.get(host);
				}
			};
			NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingIncomingDamageEvent.class, listener);
			try {
				lent.hurt(helper.getLevel().damageSources().fellOutOfWorld(), 1.0F);
			}
			finally {
				NeoForge.EVENT_BUS.unregister(listener);
			}
			helper.assertTrue(hurtSaw[0] == slot, "A hit on slot 1's Stand was handled outside its slot: " + hurtSaw[0]);
			helper.succeed();
		}
		finally {
			StandSlots.unsummonAll(host);
			host.discard();
		}
	}

	/** A hit on a slot's Stand goes to its host, as a hit on the ordinary Stand does. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotDamageToHost(GameTestHelper helper) {
		Zombie host = host(helper);
		try {
			helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
			StandPower slot = StandSlots.power(host, 1);
			StandSlotsGameTests.give(helper, slot, ModStands.MAGICIANS_RED.get());
			helper.assertTrue(StandSlots.summon(host, 1), "Could not summon slot 1's Stand");
			StandEntity lent = slot.getSummonedStandEntity();
			float before = host.getHealth();
			// a hit every Stand takes (StandKillCommandGameTests): the void's
			helper.assertTrue(lent.hurt(helper.getLevel().damageSources().fellOutOfWorld(), 4.0F) && host.getHealth() == before - 4.0F,
					"A hit on slot 1's Stand did not reach its host: " + before + " -> " + host.getHealth());
			helper.succeed();
		}
		finally {
			StandSlots.unsummonAll(host);
			host.discard();
		}
	}

	/** A slot's Stand fights with its own Stand's stats, not with those its host's ordinary Stand gives. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void slotStandStatsOwn(GameTestHelper helper) {
		Zombie host = host(helper);
		StandType own = ModStands.MAGICIANS_RED.get();
		StandType lent = ModStands.STAR_PLATINUM.get();
		StandPower base = PowerClass.STAND.attachGet(host);
		StandSlotsGameTests.give(helper, base, own);
		helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
		StandPower slot = StandSlots.power(host, 1);
		StandSlotsGameTests.give(helper, slot, lent);
		StandStats stats = lent.getStandStats();
		double expected = stats.power(slot.getStatsDevelopment());
		helper.assertTrue(expected != own.getStandStats().power(base.getStatsDevelopment()),
				"fixture: the two Stands have the same strength");
		helper.assertTrue(StandSlots.summon(host, 1), "Could not summon slot 1's Stand");
		StandEntity stand = slot.getSummonedStandEntity();
		helper.runAfterDelay(3, () -> {
			try {
				double strength = stand.getAttributeBaseValue(Attributes.ATTACK_DAMAGE);
				helper.assertTrue(strength == expected, "Slot 1's Stand has strength " + strength + ", not its own "
						+ expected);
				helper.succeed();
			}
			finally {
				StandSlots.unsummonAll(host);
				host.discard();
			}
		});
	}

	/** A slot's Stand goes with its host, as every Stand does. */
	@GameTest(template = "empty", timeoutTicks = 40)
	public static void hostRemovedSlotStandsGo(GameTestHelper helper) {
		Zombie host = host(helper);
		helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
		StandPower slot = StandSlots.power(host, 1);
		StandSlotsGameTests.give(helper, slot, ModStands.MAGICIANS_RED.get());
		helper.assertTrue(StandSlots.summon(host, 1), "Could not summon slot 1's Stand");
		StandEntity stand = slot.getSummonedStandEntity();
		host.discard();
		helper.runAfterDelay(3, () -> {
			helper.assertTrue(stand.isRemoved(), "Slot 1's Stand outlived its host");
			helper.succeed();
		});
	}

	/** A user whose only Stand is in an extra slot is a Stand user to a nullification: its Stand's projectile goes. */
	@GameTest(template = "empty", timeoutTicks = 20, batch = "rotp_stand_slots_nullification")
	public static void nullificationReachesSlots(GameTestHelper helper) {
		Zombie host = host(helper);
		FakePlayer caster = new FakePlayer(helper.getLevel(), new GameProfile(java.util.UUID.randomUUID(), "SlotNullifier"));
		SCRapierEntity rapier = null;
		try {
			Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
			caster.moveTo(at.x, at.y, at.z);
			helper.assertTrue(StandSlots.enable(host, OWNER, 1), "Could not enable the slots");
			StandSlotsGameTests.give(helper, StandSlots.power(host, 1), ModStands.SILVER_CHARIOT.get());
			helper.assertTrue(!PowerClass.STAND.attachGet(host).hasPower(), "fixture: the host has a Stand in slot 0");
			rapier = new SCRapierEntity(host, helper.getLevel());
			rapier.setPos(at.x, at.y + 1.0D, at.z);
			rapier.setNoGravity(true);
			helper.assertTrue(helper.getLevel().addFreshEntity(rapier), "Could not add the rapier");
			StandNullificationEvent.post(caster, at, 2.0D, JojoMod.resLoc("stand_slots_gametest"));
			helper.assertTrue(rapier.isRemoved(), "The projectile of a user whose Stand is in an extra slot stayed");
			helper.succeed();
		}
		finally {
			if (rapier != null) {
				rapier.discard();
			}
			caster.discard();
			host.discard();
		}
	}

	/** The slot packet comes back as it went; a slot out of 1..7 is refused. */
	@GameTest(template = "empty", timeoutTicks = 20)
	public static void slotPacketRoundTrip(GameTestHelper helper) {
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
		try {
			StandInstance stand = new StandInstance(ModStands.STAR_PLATINUM.get());
			stand.setCustomSkin(Optional.of(JojoMod.resLoc("test_skin")));
			TrStandSlotPacket sent = new TrStandSlotPacket(42, 3, Optional.of(StandInstance.NetworkData.wrap(stand)), 77, 2);
			TrStandSlotPacket.STREAM_CODEC.encode(buf, sent);
			TrStandSlotPacket received = TrStandSlotPacket.STREAM_CODEC.decode(buf);
			helper.assertTrue(received.hostId() == 42 && received.slot() == 3 && received.standEntityId() == 77
					&& received.resolveLevel() == 2 && received.standInstance().map(StandInstance.NetworkData::get).equals(Optional.of(stand))
					&& buf.readableBytes() == 0, "The slot packet did not come back as sent: " + received);
			buf.clear();
			TrStandSlotPacket.STREAM_CODEC.encode(buf, new TrStandSlotPacket(1, 0, Optional.empty(), 0, 0));
			boolean refused = false;
			try {
				TrStandSlotPacket.STREAM_CODEC.decode(buf);
			}
			catch (RuntimeException expected) {
				refused = true;
			}
			helper.assertTrue(refused, "A slot packet for slot 0 was taken");
			helper.succeed();
		}
		finally {
			buf.release();
		}
	}

	private static Zombie host(GameTestHelper helper) {
		Zombie host = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 1);
		host.setNoGravity(true);
		return host;
	}
}
