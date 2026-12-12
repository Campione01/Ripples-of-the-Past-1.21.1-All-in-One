package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.StandMoveNames;
import rotp.core.core.JojoRegistries;
import rotp.core.powersystem.PowerClass;

/**
 * UC-D34 (TW-BT4-2): a single-skill seal on a Gold Experience Requiem user can name Return to Zero. The server lists
 * the user's moves on his mark row; the page's reading of that row must name Return to Zero by its own name (as the
 * page's StandMoveNames reads it) and accept it by the row's facts (the shared OverwriteAvailability), as the server's
 * quote and immediate write do. The page's own row tables and cycler are covered by the client-side contract.
 */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohSealMovePickerGameTests {
    private static final String GER = "geraddon";
    private static final ResourceLocation ZEROING = ResourceLocation.fromNamespaceAndPath(GER,
            "ger_stand/ger_return_to_zero");

    private TwohSealMovePickerGameTests() {}

    @GameTest(template = "empty", batch = "twoh_seal_move_picker", timeoutTicks = 40)
    public static void ucd34ReturnToZeroCanBeChosenForASingleSeal(GameTestHelper helper) {
        if (!ModList.get().isLoaded(GER)) {
            helper.assertTrue(!Boolean.getBoolean("rotp.twoh.gametest.requireGer"),
                    "UC-D34 needs geraddon in this run");
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var server = level.getServer();
        boolean pvp = server.isPvpAllowed();
        boolean hostility = TwohConfig.overwriteHostileOnPlayers();
        List<CustomPacketPayload> payloads = new ArrayList<>();
        var author = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                payloads.add(custom.payload());
            }
        });
        var target = new TwohMockPlayer(helper);
        try {
            server.setPvpAllowed(true);
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            NetworkRegistry.configureMockConnection(author.connection.getConnection());
            NetworkRegistry.configureMockConnection(target.connection.getConnection());
            target.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 1))));
            level.addNewPlayer(author);
            level.addNewPlayer(target);
            var twoh = PowerClass.STAND.attachGet(author);
            twoh.setStand(TheWorldOverHeavenAddon.TWOH.get());
            helper.assertTrue(twoh.getPowerType().summon(author, twoh), "UC-D34 could not summon TWOH");
            var ger = JojoRegistries.DEFAULT_STANDS_REG.get(ResourceLocation.fromNamespaceAndPath(GER, "ger_stand"));
            helper.assertTrue(ger != null, "UC-D34 the GER Stand is not registered");
            var requiem = PowerClass.STAND.attachGet(target);
            requiem.setStand(ger);
            helper.assertTrue(ger.summon(target, requiem), "UC-D34 could not summon GER");
            TwohSoulEnergy.set(author, 100_000);
            helper.assertTrue(OverwriteMarks.contact(author, target), "UC-D34 could not mark the GER user");
            helper.assertTrue(new TwohOverwriteRuntime().openPage(author), "UC-D34 the Truth Page did not open");

            var page = last(payloads, OverwritePagePayload.class);
            var mark = page.marks().stream().filter(row -> row.entityId() == target.getId()).findFirst().orElse(null);
            helper.assertTrue(mark != null, "UC-D34 the GER user has no mark row");
            var moves = mark.snapshot().sealableAbilities();
            int move = moves.indexOf(ZEROING);
            helper.assertTrue(move >= 0, "UC-D34 Return to Zero is not among the moves " + moves);
            int seal = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("seal_ability"));
            var definition = OverwriteDefinitions.current().operation(seal);
            helper.assertTrue(definition.options().isEmpty(), "UC-D34 the catalogue now lists the seal's options");
            var named = StandMoveNames.of(mark.snapshot().standTypeId(), moves.get(move));
            helper.assertTrue(named.getContents() instanceof TranslatableContents name
                            && name.getKey().equals("geraddon.ability.ger_return_to_zero"),
                    "UC-D34 Return to Zero is not named by its own key: " + named);
            helper.assertValueEqual(OverwriteAvailability.check(definition, mark.facts().availability(),
                    TwohOverwriteView.rules(), 0, moves.get(move).toString()), Code.OK,
                    "UC-D34 the row's reading of sealing Return to Zero");

            var ref = new TargetRef(TargetKind.MARK, mark.row());
            var operation = new Operation(seal, TargetMode.CROSSHAIR, 0, -1, move, false, null, -1);
            var selection = new OverwriteQuotes.Selection(ref, operation);
            TwohOverwriteRuntime.quoteOperations(author, new OverwriteQuotes.Request(page.nonce(), 7, List.of(selection)));
            var quote = last(payloads, OverwriteQuotes.Reply.class).quotes().getFirst();
            helper.assertValueEqual(quote.status(), Code.OK, "UC-D34 the server's quote for sealing Return to Zero");
            TwohOverwriteRuntime.arm(author, new OverwriteClientPayloads.Arm(page.nonce(), ref, operation, -1));
            var result = last(payloads, OverwriteChargeV2Payload.class).results().getFirst();
            helper.assertValueEqual(result.code(), ResultCode.SUCCESS, "UC-D34 the seal must write immediately");
            var records = OverwriteStates.records(target).stream()
                    .filter(record -> record.author().equals(author.getUUID()) && record.operation().equals(definition.id()))
                    .toList();
            helper.assertTrue(records.size() == 1 && ZEROING.toString().equals(records.getFirst().option()),
                    "UC-D34 the written seal does not name Return to Zero: " + records);
        } finally {
            server.setPvpAllowed(pvp);
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(hostility);
            OverwriteMarks.clear(author);
        }
        helper.succeed();
    }

    private static <T extends CustomPacketPayload> T last(List<CustomPacketPayload> payloads, Class<T> type) {
        return payloads.reversed().stream().filter(type::isInstance).map(type::cast).findFirst()
                .orElseThrow(() -> new AssertionError("UC-D34 no " + type.getSimpleName() + " was sent"));
    }
}
