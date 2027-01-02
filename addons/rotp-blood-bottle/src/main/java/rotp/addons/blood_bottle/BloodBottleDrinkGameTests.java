package rotp.addons.blood_bottle;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.core.init.power.ModPlayerPowers;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.playerpower.PlayerPower;

@GameTestHolder(BloodBottleAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BloodBottleDrinkGameTests {
    private BloodBottleDrinkGameTests() {}

    @GameTest(template = "empty", batch = "blood_bottle_drink", timeoutTicks = 160)
    public static void aHamonUserHasThreeSecondsToLetGo(GameTestHelper helper) {
        ServerPlayer user = player(helper, "bottle-hamon");
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
        power.setPowerType(ModPlayerPowers.HAMON.get());
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BloodBottleAddon.BLOOD_BOTTLE.get()));
        drink(helper, user);
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(user.isUsingItem() && power.getPowerType() == ModPlayerPowers.HAMON.get(),
                    "Hamon was gone before the three seconds were over");
            user.releaseUsingItem();
        });
        helper.runAfterDelay(55, () -> {
            helper.assertTrue(power.getPowerType() == ModPlayerPowers.HAMON.get()
                            && user.getMainHandItem().is(BloodBottleAddon.BLOOD_BOTTLE.get()),
                    "Letting go did not break the drinking off");
            drink(helper, user);
        });
        helper.runAfterDelay(120, () -> {
            boolean vampire = power.getPowerType() == ModPlayerPowers.VAMPIRISM.get();
            boolean hamon = power.holds(ModPlayerPowers.HAMON);
            boolean emptied = user.getMainHandItem().is(Items.GLASS_BOTTLE);
            user.getServer().getPlayerList().remove(user);
            helper.assertTrue(vampire && emptied, "Drinking to the end did not make a vampire");
            helper.assertTrue(hamon, "The vampire came in the place of Hamon instead of beside it");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "blood_bottle_drink", timeoutTicks = 100)
    public static void theBottleFeedsTheZombieBehindTheHamonBar(GameTestHelper helper) {
        ServerPlayer user = player(helper, "bottle-both");
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
        power.setPowerType(ModPlayerPowers.ZOMBIE.get());
        power.setPowerType(ModPlayerPowers.HAMON.get());
        var held = power.heldTypes();
        var zombie = power.getCurTypeData(ModPlayerPowers.ZOMBIE).orElseThrow();
        zombie.setEnergy(user, 0.0F);
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BloodBottleAddon.BLOOD_BOTTLE.get()));
        drink(helper, user);
        helper.runAfterDelay(70, () -> {
            float energy = zombie.getEnergy();
            var after = power.heldTypes();
            boolean emptied = user.getMainHandItem().is(Items.GLASS_BOTTLE);
            user.getServer().getPlayerList().remove(user);
            helper.assertTrue(emptied && energy > 0.0F, "The blood did not reach the zombie: energy " + energy);
            helper.assertTrue(after.equals(held), "Feeding the zombie changed what its user holds: " + after);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "blood_bottle_drink", timeoutTicks = 60)
    public static void whoeverHasNoHamonDrinksAsFastAsBefore(GameTestHelper helper) {
        ServerPlayer user = player(helper, "bottle-plain");
        PlayerPower power = PowerClass.PLAYER_POWER.attachGet(user);
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BloodBottleAddon.BLOOD_BOTTLE.get()));
        drink(helper, user);
        helper.runAfterDelay(20, () -> {
            boolean vampire = power.getPowerType() == ModPlayerPowers.VAMPIRISM.get();
            user.getServer().getPlayerList().remove(user);
            helper.assertTrue(vampire, "Without Hamon the bottle must be drunk within a second");
            helper.succeed();
        });
    }

    private static void drink(GameTestHelper helper, ServerPlayer user) {
        user.gameMode.useItem(user, user.level(), user.getMainHandItem(), InteractionHand.MAIN_HAND);
        helper.assertTrue(user.isUsingItem(), "The bottle could not be drunk");
    }

    private static ServerPlayer player(GameTestHelper helper, String name) {
        var level = helper.getLevel();
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation()) {
            @Override
            public void tick() {
                super.tick();
                // The embedded connection has no network tick to run the player's own lifecycle.
                doTick();
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        player.setNoGravity(true);
        return player;
    }
}
