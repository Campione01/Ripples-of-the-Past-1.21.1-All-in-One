package rotp.addons.tempdisc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import rotp.core.JojoModConfig;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.core.JojoMod;
import rotp.core.core.JojoRegistries;
import rotp.core.gametest.GameTestStandUsers;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** A refused disc says why, once: the holder of its Stand, a loan, the cooldown, a used-up disc. */
@GameTestHolder(TempDiscAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TempDiscRefusalGameTests {
    private static final List<String> UNIQUENESS = List.of("Stand settings", "Stand uniqueness");

    private TempDiscRefusalGameTests() {}

    // The put-out disc's record is used up, so the old check refused without a word; the Stand is another player's
    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 40)
    public static void aPutOutDiscOfAHeldStandNamesItsHolder(GameTestHelper helper) {
        try (Table table = new Table(helper)) {
            Viewer holder = table.join("DiscHolder");
            Viewer user = table.join("DiscUser");
            StandType held = table.type("hierophant_green");
            table.grant(holder, held);
            table.grant(user, table.type("star_platinum"));
            ItemStack disc = table.usedUpPutOutDisc(user, held);
            helper.assertTrue(table.use(user, disc) == InteractionResult.FAIL && user.refusals.size() == 1,
                    "The refusal of a held Stand's put-out disc was silent or repeated: " + user.keys());
            TranslatableContents said = (TranslatableContents) user.refusals.getFirst().getContents();
            helper.assertTrue(said.getKey().equals("jojo.uniqueness.held_by") && said.getArgs().length == 2
                            && said.getArgs()[1] instanceof Component name
                            && name.getString().equals(holder.getDisplayName().getString()),
                    "The refusal did not name the holder: " + user.keys());
            helper.assertTrue(table.power(user).getPowerType() == table.type("star_platinum")
                            && table.power(user).temporaryLoanId() == null && disc.getCount() == 1,
                    "A refused disc changed the user's Stand or was spent");
        }
        helper.succeed();
    }

    // The holder's notice came from the core's veto and stays the only one; the check before it must not add a second
    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 40)
    public static void anUnmarkedDiscOfAHeldStandShowsOneMessage(GameTestHelper helper) {
        try (Table table = new Table(helper)) {
            Viewer holder = table.join("DiscHolderTwo");
            Viewer user = table.join("DiscUserTwo");
            StandType held = table.type("hierophant_green");
            table.grant(holder, held);
            table.grant(user, table.type("star_platinum"));
            ItemStack disc = StandDiscItem.withStand(new StandInstance(held));
            helper.assertTrue(table.use(user, disc) == InteractionResult.FAIL && user.refusals.size() == 1
                            && key(user.refusals.getFirst()).equals("jojo.uniqueness.held_by"),
                    "An unmarked disc of a held Stand did not show exactly the holder's notice: " + user.keys());
            helper.assertTrue(table.power(user).temporaryLoanId() == null && disc.getCount() == 1,
                    "A refused unmarked disc started a loan or was spent");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 60)
    public static void aLoanAndItsCooldownRefuseOtherDiscsWithAReason(GameTestHelper helper) {
        int duration = TempDiscAddon.DURATION_SECONDS.get();
        int cooldown = TempDiscAddon.COOLDOWN_SECONDS.get();
        try (Table table = new Table(helper)) {
            TempDiscAddon.DURATION_SECONDS.set(1);
            TempDiscAddon.COOLDOWN_SECONDS.set(4);
            Viewer user = table.join("DiscLoaner");
            StandType original = table.type("star_platinum");
            table.grant(user, original);
            helper.assertTrue(table.use(user, StandDiscItem.withStand(new StandInstance(table.type("the_world"))))
                            .consumesAction() && table.power(user).temporaryLoanId() != null && user.refusals.isEmpty(),
                    "Fixture: the loan did not start without a message");
            ItemStack other = StandDiscItem.withStand(new StandInstance(table.type("crazy_diamond")));
            helper.assertTrue(table.use(user, other) == InteractionResult.FAIL && user.keys().equals(List.of("jojo.disc.loan")),
                    "A disc during a loan did not say so: " + user.keys());
            user.refusals.clear();
            for (int tick = 0; tick < 20; tick++) {
                user.doTick();
            }
            helper.assertTrue(table.power(user).temporaryLoanId() == null && table.power(user).getPowerType() == original,
                    "Fixture: the loan did not end");
            // past the forty ticks for which the refusal keeps every countdown off the line
            for (int tick = 0; tick < 65; tick++) {
                user.doTick();
            }
            helper.assertTrue(user.timers.isEmpty(), "The time after the return was counted down: " + user.timers);
            helper.assertTrue(table.use(user, other) == InteractionResult.FAIL && user.keys().equals(List.of("jojo.disc.cannot_use")),
                    "A disc during the cooldown did not say so: " + user.keys());
        }
        finally {
            TempDiscAddon.DURATION_SECONDS.set(duration);
            TempDiscAddon.COOLDOWN_SECONDS.set(cooldown);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 40)
    public static void aUsedUpPutOutDiscSaysItIsUnavailable(GameTestHelper helper) {
        try (Table table = new Table(helper)) {
            Viewer user = table.join("DiscUnavailable");
            table.grant(user, table.type("star_platinum"));
            ItemStack disc = table.usedUpPutOutDisc(user, table.type("the_world"));
            helper.assertTrue(table.use(user, disc) == InteractionResult.FAIL && user.keys().equals(List.of("jojo.disc.unavailable")),
                    "A used-up put-out disc did not say it is unavailable: " + user.keys());
        }
        helper.succeed();
    }

    // The countdown shares the action bar with the refusal: its next whole second must not wipe the reason off at once
    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 60)
    public static void aRefusalIsNotWipedByTheCountdown(GameTestHelper helper) {
        int duration = TempDiscAddon.DURATION_SECONDS.get();
        try (Table table = new Table(helper)) {
            TempDiscAddon.DURATION_SECONDS.set(10);
            Viewer user = table.join("DiscCountdown");
            table.grant(user, table.type("star_platinum"));
            helper.assertTrue(table.use(user, StandDiscItem.withStand(new StandInstance(table.type("the_world"))))
                            .consumesAction() && table.power(user).temporaryLoanId() != null,
                    "Fixture: the loan did not start");
            for (int tick = 0; tick < 10; tick++) {
                user.doTick();
            }
            helper.assertTrue(user.timers.isEmpty(), "Fixture: the countdown spoke before its first whole second: " + user.timers);
            helper.assertTrue(table.use(user, StandDiscItem.withStand(new StandInstance(table.type("crazy_diamond"))))
                            == InteractionResult.FAIL && user.keys().equals(List.of("jojo.disc.loan")),
                    "Fixture: the second disc was not refused: " + user.keys());
            for (int tick = 0; tick < 40; tick++) {
                user.doTick();
            }
            helper.assertTrue(user.timers.isEmpty(), "The countdown wrote over the refusal within two seconds: " + user.timers);
            for (int tick = 0; tick < 10; tick++) {
                user.doTick();
            }
            helper.assertTrue(user.timers.equals(List.of("0:07")),
                    "The countdown did not resume with the time left, 0:07: " + user.timers);
        }
        finally {
            TempDiscAddon.DURATION_SECONDS.set(duration);
        }
        helper.succeed();
    }

    // Every message on that line holds the countdown back, not only the add-on's own: the core's refusals (the Stand arrow
    // of a player who has a Stand, an ejected disc) were gone within a few ticks. The message is sent as the core sends it.
    @GameTest(template = "empty", templateNamespace = TempDiscAddon.MOD_ID, timeoutTicks = 100)
    public static void aMessageOfTheCoreHoldsTheCountdownBackForFortyTicks(GameTestHelper helper) {
        int duration = TempDiscAddon.DURATION_SECONDS.get();
        try (Table table = new Table(helper)) {
            TempDiscAddon.DURATION_SECONDS.set(10);
            Viewer user = table.join("DiscCoreLine");
            user.wire = true;
            table.grant(user, table.type("star_platinum"));
            helper.assertTrue(table.use(user, StandDiscItem.withStand(new StandInstance(table.type("the_world"))))
                            .consumesAction() && table.power(user).temporaryLoanId() != null,
                    "Fixture: the loan did not start");
            for (int tick = 0; tick < 21; tick++) {
                user.doTick();
            }
            helper.assertTrue(user.timers.equals(List.of("0:09")),
                    "The countdown did not show its own first second, or held itself back: " + user.timers);
            user.timers.clear();
            user.displayClientMessage(Component.translatable("jojo.chat.message.already_have_stand"), true);
            for (int tick = 0; tick < 40; tick++) {
                user.doTick();
            }
            helper.assertTrue(user.timers.isEmpty(),
                    "The countdown wrote over the core's message within forty ticks: " + user.timers);
            for (int tick = 0; tick < 19; tick++) {
                user.doTick();
            }
            helper.assertTrue(user.timers.equals(List.of("0:06")),
                    "The countdown did not resume with the time left, 0:06: " + user.timers);
        }
        finally {
            TempDiscAddon.DURATION_SECONDS.set(duration);
        }
        helper.succeed();
    }

    private static String key(Component message) {
        return ((TranslatableContents) message.getContents()).getKey();
    }

    // A logged-in player, since the uniqueness rules count only players on the server's list; his action bar is kept
    private static final class Viewer extends ServerPlayer {
        final List<Component> refusals = new ArrayList<>();
        final List<String> timers = new ArrayList<>();
        boolean wire;

        Viewer(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation information) {
            super(server, level, profile, information);
        }

        @Override
        public void displayClientMessage(Component message, boolean actionBar) {
            if (!actionBar) {
                return;
            }
            if (message.getContents() instanceof TranslatableContents) {
                refusals.add(message);
            }
            else {
                timers.add(message.getString());
            }
            if (wire) {
                super.displayClientMessage(message, true);
            }
        }

        List<String> keys() {
            return refusals.stream().map(TempDiscRefusalGameTests::key).toList();
        }
    }

    /** Real players on an empty registry, none of whom may share a Stand; everything goes back at close. */
    private static final class Table implements AutoCloseable {
        final GameTestHelper helper;
        final MinecraftServer server;
        final PlayerStandRegistry registry;
        final StandHolders counts;
        final CompoundTag registryBefore;
        final GameTestStandUsers.AutoCloseableScope counted = GameTestStandUsers.playersCounted();
        final boolean revealBefore;
        final List<Viewer> players = new ArrayList<>();

        Table(GameTestHelper helper) {
            this.helper = helper;
            server = helper.getLevel().getServer();
            registry = PlayerStandRegistry.get(server);
            counts = StandHolders.get(server);
            registryBefore = registry.save(new CompoundTag(), helper.getLevel().registryAccess());
            registry.readFrom(new CompoundTag());
            revealBefore = this.<Boolean>setting("revealHolderToPlayers").get();
            this.<Boolean>setting("revealHolderToPlayers").set(true);
        }

        @SuppressWarnings("unchecked")
        private <T> ModConfigSpec.ConfigValue<T> setting(String key) {
            ModConfigSpec.ConfigValue<T> value = JojoModConfig.COMMON_SPEC.getValues().get(
                    List.of(UNIQUENESS.get(0), UNIQUENESS.get(1), key));
            helper.assertTrue(value != null, "No setting " + key);
            return value;
        }

        StandType type(String id) {
            StandType type = JojoRegistries.DEFAULT_STANDS_REG.get(JojoMod.resLoc(id));
            helper.assertTrue(type != null, "Missing registered Stand " + id);
            return type;
        }

        Viewer join(String name) {
            GameProfile profile = new GameProfile(UUID.randomUUID(), name);
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
            Viewer player = new Viewer(server, helper.getLevel(), profile, cookie.clientInformation());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
            player.setGameMode(GameType.SURVIVAL);
            players.add(player);
            return player;
        }

        StandPower power(ServerPlayer player) {
            return PowerClass.STAND.attachGet(player);
        }

        void grant(ServerPlayer player, StandType type) {
            helper.assertTrue(StandPowerTransitions.insert(power(player), new StandInstance(type)).applied(),
                    "Could not grant " + type.getId() + " to " + player.getGameProfile().getName());
        }

        // a disc that was put out and whose record is gone, as when the same disc is used twice
        ItemStack usedUpPutOutDisc(ServerPlayer owner, StandType type) {
            helper.assertTrue(counts.getOnDisc(type.getId()) == 0, "Fixture: " + type.getId() + " already has a disc record");
            ItemStack disc = StandDiscItem.withStand(new StandInstance(type));
            StandDiscItem.markPutOut(owner, disc);
            helper.assertTrue(counts.takeFromDisc(type.getId()) && StandDiscItem.isPutOut(disc)
                            && counts.getOnDisc(type.getId()) == 0,
                    "Fixture: the disc is not a put-out disc with a used-up record");
            return disc;
        }

        InteractionResult use(ServerPlayer player, ItemStack disc) {
            player.setItemInHand(InteractionHand.MAIN_HAND, disc);
            return player.gameMode.useItem(player, player.serverLevel(), disc, InteractionHand.MAIN_HAND);
        }

        @Override
        public void close() {
            for (Viewer player : players) {
                StandPower power = StandPower.get(player);
                if (power != null && power.temporaryLoanId() != null) {
                    StandPowerTransitions.abortTemporaryLoan(power);
                }
                counts.setHeld(player.getUUID(), null);
                server.getPlayerList().remove(player);
            }
            counted.close();
            this.<Boolean>setting("revealHolderToPlayers").set(revealBefore);
            registry.readFrom(registryBefore);
        }
    }
}
