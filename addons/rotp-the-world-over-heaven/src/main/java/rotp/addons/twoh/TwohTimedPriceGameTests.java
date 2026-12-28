package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.HoldDomain;
import rotp.addons.twoh.net.OverwriteWire.HoldKey;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.powersystem.PowerClass;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;

/** What lasts only a while costs less, by the time that is really written. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohTimedPriceGameTests {
    private static final String BATCH = "twoh_timed_prices";
    private static final long SOULS = 20_000;

    private TwohTimedPriceGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void aShorterTimeOfHisOwnChoiceCostsLess(GameTestHelper helper) {
        var writer = writer(helper, packet -> {});
        // Every part leaves it open until restored, and he may still ask for less.
        TwohBodyScaleGameTests.hold(writer, CorpsePower.allPartIds());
        var zombie = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.ZOMBIE, new BlockPos(3, 1, 3)));
        try {
            // 50 to forbid moving, 25 to calm; 1.5 for a monster
            writes(helper, writer, zombie, "will_forbid", "move", 0, 75, 0);
            writes(helper, writer, zombie, "will_forbid", "move", 60, 38, 60);
            writes(helper, writer, zombie, "will_forbid", "move", 600, 57, 600);
            writes(helper, writer, zombie, "will_pacify", "", 0, 38, 0);
            writes(helper, writer, zombie, "will_pacify", "", 60, 19, 60);
        } finally {
            zombie.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void everyBanHasItsOwnTimePriceAndUndo(GameTestHelper helper) {
        var writer = writer(helper, packet -> {});
        TwohBodyScaleGameTests.hold(writer, CorpsePower.allPartIds());
        var zombie = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.ZOMBIE, new BlockPos(3, 1, 3)));
        try {
            writes(helper, writer, zombie, "will_forbid", "move", 0, 75, 0);
            writes(helper, writer, zombie, "will_forbid", "jump", 60, 19, 60);
            writes(helper, writer, zombie, "will_forbid", "move", 60, 38, 60);
            helper.assertValueEqual(bans(zombie), List.of("jump", "move"), "What the zombie is forbidden");
            helper.assertTrue(OverwriteStates.authored(writer).stream().map(row -> row.description()).distinct().count() == 2,
                    "His own list calls both by one name: " + OverwriteStates.authored(writer));

            OverwriteStates.restore(zombie, OverwriteStates.records(zombie).getLast().id());
            helper.assertTrue(bans(zombie).equals(List.of("jump")) && zombie.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0
                    && zombie.getAttributeValue(Attributes.JUMP_STRENGTH) == 0, "Undone alone, the ban on moving left " + bans(zombie));
            lasts(helper, zombie, "will_forbid", "jump", 60);
        } finally {
            zombie.discard();
        }
        helper.succeed();
    }

    private static List<String> bans(LivingEntity target) {
        return OverwriteStates.records(target).stream().map(OverwriteStates.StateRecord::option).toList();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void hisPartsBoundTheTimeHeAsksFor(GameTestHelper helper) {
        var writer = writer(helper, packet -> {});
        TwohBodyScaleGameTests.hold(writer, Set.of());
        var victim = player(helper, packet -> {});
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        server.setPvpAllowed(true);
        try {
            if (TwohCorpseLimits.restrictionsEnabled()) {
                // 25 to forbid an attack, 4 for a player, and at most a minute without the head
                writes(helper, writer, victim, "will_forbid", "attack", 0, 50, 60);
                writes(helper, writer, victim, "will_forbid", "attack", 30, 50, 30);
                writes(helper, writer, victim, "will_forbid", "attack", 600, 50, 60);
            } else {
                writes(helper, writer, victim, "will_forbid", "attack", 0, 100, 0);
            }
        } finally {
            server.setPvpAllowed(pvp);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void thePageQuotesTheTimeHeSet(GameTestHelper helper) {
        var replies = new ArrayList<OverwriteQuotes.Reply>();
        var writer = writer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof OverwriteQuotes.Reply reply) {
                replies.add(reply);
            }
        });
        TwohBodyScaleGameTests.hold(writer, CorpsePower.allPartIds());
        var zombie = TwohCreatureTestFixtures.spawnWithoutChanceStand(() -> helper.spawn(EntityType.ZOMBIE, new BlockPos(3, 1, 3)));
        try {
            helper.assertTrue(OverwriteMarks.contact(writer, zombie) && new TwohOverwriteRuntime().openPage(writer),
                    "Could not open the page");
            var nonce = TwohOverwriteRuntime.state(writer).session.nonce();
            var stop = OverwriteDefinitions.current().operation(id("will_forbid"));
            var ref = new TargetRef(TargetKind.MARK, 0);
            var wire = new Operation(OverwriteDefinitions.current().indexOf(stop.id()), TargetMode.CROSSHAIR, 0, -1,
                    stop.options().indexOf("move"), false, null, -1);
            var selection = new OverwriteQuotes.Selection(ref, wire);
            var request = new OverwriteQuotes.Request(nonce, 1, List.of(selection));

            TwohOverwriteChecks.quoteOperations(writer, request);
            TwohOverwriteSession.setHold(writer, new OverwriteClientPayloads.SetHold(nonce,
                    new HoldKey(HoldDomain.OPERATION, stop.id()), 60));
            TwohOverwriteChecks.quoteOperations(writer, request);
            helper.assertValueEqual(replies.stream().map(reply -> reply.quotes().getFirst().souls()).toList(), List.of(75L, 38L),
                    "Until restored, then for the minute he set");

            TwohSoulEnergy.set(writer, SOULS);
            TwohOverwriteWrites.arm(writer, new OverwriteClientPayloads.Arm(nonce, ref, wire, -1).withHoldSeconds(60));
            helper.assertValueEqual(TwohSoulEnergy.get(writer), SOULS - 38, "Souls after the write the page quoted");
            lasts(helper, zombie, "will_forbid", "move", 60);
        } finally {
            TwohOverwriteRuntime.clear(writer);
            zombie.discard();
        }
        helper.succeed();
    }

    /** Quotes and writes it for {@code asked} seconds (0 for as long as he may); it must last {@code seconds}, 0 until restored. */
    private static void writes(GameTestHelper helper, TwohMockPlayer writer, LivingEntity target, String operation, String option,
            int asked, long souls, int seconds) {
        String what = operation + " " + option + " for " + asked + " s";
        var bound = new TwohOverwriteRuntime.Bound(TargetKind.CROSSHAIR, target.getUUID(), false);
        var order = new TwohOverwriteOrder(id(operation), TargetMode.CROSSHAIR, 0, "", option, false, null)
                .withProcessSeconds(asked);
        TwohSoulEnergy.set(writer, SOULS);
        var quote = TwohOverwriteChecks.check(writer, bound, order);
        helper.assertTrue(quote.code() == Code.OK && quote.cost() == souls, what + " is quoted at " + quote + ", not " + souls);
        helper.assertValueEqual(TwohOverwriteWrites.write(writer, bound, new TargetRef(TargetKind.CROSSHAIR, -1), order).code(),
                ResultCode.SUCCESS, what);
        helper.assertValueEqual(TwohSoulEnergy.get(writer), SOULS - souls, "Souls after " + what);
        lasts(helper, target, operation, option, seconds);
    }

    private static void lasts(GameTestHelper helper, LivingEntity target, String operation, String option, int seconds) {
        var state = OverwriteStates.records(target).stream()
                .filter(row -> row.operation().equals(id(operation)) && row.option().equals(option)).findFirst().orElseThrow();
        helper.assertValueEqual(state.expiresGameTime() == 0 ? 0 : state.expiresGameTime() - state.createdGameTime(),
                20L * seconds, "The ticks that " + operation + " lasts");
    }

    private static TwohMockPlayer writer(GameTestHelper helper, Consumer<Packet<?>> sent) {
        var writer = player(helper, sent);
        var stand = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(writer);
        power.setStand(stand);
        helper.assertTrue(stand.summon(writer, power), "Could not summon the Stand");
        return writer;
    }

    private static TwohMockPlayer player(GameTestHelper helper, Consumer<Packet<?>> sent) {
        var player = new TwohMockPlayer(helper, sent);
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        helper.getLevel().addNewPlayer(player);
        return player;
    }
}
