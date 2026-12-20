package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import com.mojang.authlib.GameProfile;

import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.time.EntityTimeRates;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.entity_externalcontainer.ModdedContainerClickType;
import rotp.core.subsystems.entity_externalcontainer.PlayerExternalContainers;
import rotp.core.subsystems.entity_externalcontainer._stand.StandHandsContainerMenu;
import rotp.core.subsystems.entity_externalcontainer.packet.ClExtendedContainerClickPacket;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A user whose own clock is stopped moves no item through the Stand's hands, as vanilla's inventory packets deny. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StandTransferFreezeGameTests {
	private static final Map<Entity, Float> FROZEN = new WeakHashMap<>();

	static {
		EntityTimeRates.registerPersonalClock(JojoMod.resLoc("gametest_stand_transfer_freeze"),
				entity -> FROZEN.getOrDefault(entity, EntityTimeRates.NO_RATE));
	}

	private StandTransferFreezeGameTests() {}

	@GameTest(template = "empty")
	public static void aPersonallyFrozenUserTakesNothingFromTheStandsHands(GameTestHelper helper) {
		var level = helper.getLevel();
		Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		FakePlayer user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "FrozenStandHands"));
		IPayloadContext context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
				new Class<?>[] { IPayloadContext.class }, (proxy, method, args) -> {
					if (method.getName().equals("player")) return user;
					throw new UnsupportedOperationException(method.getName());
				});
		user.setPos(at);
		helper.assertTrue(level.addFreshEntity(user), "Could not add the user");
		StandEntity stand = null;
		PlayerExternalContainers containers = PlayerExternalContainers.get(user);
		int id = -1;
		try {
			StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc("star_platinum"));
			StandPower power = PowerClass.STAND.attachGet(user);
			helper.assertTrue(type != null && StandPowerTransitions.insert(power, new StandInstance(type)).status()
					== StandPowerTransitions.Status.APPLIED && type.summon(user, power), "Could not summon Star Platinum");
			stand = power.getSummonedStandEntity();
			stand.setPos(at);
			stand.summonLockTicks = 0;
			stand.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
			id = containers.openMenu(StandHandsContainerMenu.createServerSide(stand), null).orElseThrow();
			var menu = containers.getContainer(id);
			var take = new ClExtendedContainerClickPacket(id, true, menu.getStateId(), 0, 0,
					ModdedContainerClickType.PICKUP, ItemStack.EMPTY, new Int2ObjectOpenHashMap<>());
			FROZEN.put(user, 0.0F);
			helper.assertTrue(EntityTimeRates.isPersonallyFrozen(user), "Fixture: the user's own clock did not stop");
			send(take, context, level.registryAccess());
			helper.assertTrue(menu.getCarried().isEmpty() && stand.getMainHandItem().is(Items.BOW),
					"A personally frozen user took the bow through the Stand hands menu");
		}
		finally {
			FROZEN.remove(user);
			if (id >= 0) containers.closeMenu(id);
			if (stand != null) stand.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			GameTestPlayers.discardAfterFailedSetup(user);
		}
		helper.succeed();
	}

	// The handler constructor writes the packet's static type. Restore the registered instance even on failure.
	// The packet goes through the wire codec first, as a dedicated server reads it.
	private static void send(ClExtendedContainerClickPacket packet, IPayloadContext context, RegistryAccess registries) {
		try {
			Field field = packet.getClass().getDeclaredField("type");
			field.setAccessible(true);
			var registered = packet.type();
			try {
				var handler = new ClExtendedContainerClickPacket.Handler(registered.id());
				RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
				ClExtendedContainerClickPacket read;
				try {
					handler.encode(packet, wire);
					read = handler.decode(wire);
				}
				finally {
					wire.release();
				}
				handler.handle(read, context);
			}
			finally {
				field.set(null, registered);
			}
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Could not restore the packet type", e);
		}
	}
}
