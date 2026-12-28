package rotp.core.gametest;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.core.JojoMod;
import rotp.core.network.c2s.ClNoParamsPacket;
import rotp.core.network.c2s.ClNoParamsPacket.PacketType;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

/** 1.16 StandPower.toggleSummon: without a Stand the summon key answers in the action bar, and names a saved Stand that is not installed. */
@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SummonKeyWithoutStandGameTests {
	private SummonKeyWithoutStandGameTests() {}

	@GameTest(template = "empty")
	public static void theSummonKeyAnswersAPlayerWithoutAStand(GameTestHelper helper) {
		List<Component> told = new ArrayList<>();
		FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "NoStand")) {
			@Override
			public void displayClientMessage(Component message, boolean actionBar) {
				told.add(actionBar ? message : Component.literal("in the chat: ").append(message));
			}
		};
		StandPower power = PowerClass.STAND.attachGet(player);
		press(player, PacketType.SUMMON_STAND);
		press(player, PacketType.STAND_CANCEL_ACTION);
		helper.assertValueEqual(told, List.<Component>of(Component.translatable("jojo.chat.message.no_stand")),
				"The answers to the summon key, then the cancel key, of a player without a Stand");

		var registries = helper.getLevel().registryAccess();
		for (var missing : Map.of("rotp_gone_addon:gone_stand", "jojo.chat.message.no_stand.addon",
				JojoMod.MOD_ID + ":gone_stand", "jojo.chat.message.no_stand.mod_version").entrySet()) {
			CompoundTag stand = new CompoundTag();
			stand.putString("stand_type", missing.getKey());
			CompoundTag saved = power.serializeNBT(registries);
			saved.put("StandInstance", stand);
			power.deserializeNBT(registries, saved);
			told.clear();
			press(player, PacketType.SUMMON_STAND);
			helper.assertValueEqual(told, List.<Component>of(Component.translatable(missing.getValue(), missing.getKey())),
					"The answer with the saved Stand " + missing.getKey());
		}
		helper.succeed();
	}

	// a Handler's constructor writes the packet's static type: the registered one goes back in
	private static void press(Player player, PacketType command) {
		ClNoParamsPacket packet = ClNoParamsPacket.of(command);
		var context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(), new Class<?>[] { IPayloadContext.class },
				(proxy, method, args) -> {
					if (method.getName().equals("player")) return player;
					throw new UnsupportedOperationException(method.getName());
				});
		try {
			Field type = ClNoParamsPacket.class.getDeclaredField("type");
			type.setAccessible(true);
			var registered = packet.type();
			try {
				new ClNoParamsPacket.Handler(registered.id()).handle(packet, context);
			}
			finally {
				type.set(null, registered);
			}
		}
		catch (ReflectiveOperationException e) {
			throw new IllegalStateException("Could not restore the packet type", e);
		}
	}
}
