package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.net.OverwriteWire.WorldZone;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.timeflow.TimeFlowSpec;
import rotp.addons.twoh.timeflow.TwohTimeFlow;
import rotp.addons.twoh.worldrules.TwohWorldRules;
import rotp.addons.twoh.worldrules.TwohWorldRules.Request;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Form;
import rotp.addons.twoh.worldrules.WorldRuleDefinition.Scope;
import rotp.addons.twoh.worldrules.WorldRuleZone;
import rotp.core.powersystem.PowerClass;

/** An author's own world rules: what the World tab lists and undoes, and how many the Saint's Corpse lets stand. */
@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohOwnWorldRuleGameTests {
    private static final String BATCH = "twoh_own_world_rules";
    private static final TargetRef HERE = new TargetRef(TargetKind.WORLD, -1);

    private TwohOwnWorldRuleGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void ownInscriptionsOfEveryDimensionAreUndoneFromTheList(GameTestHelper helper) {
        var author = new Author(helper, CorpsePower.allPartIds());
        var stranger = new Author(helper, CorpsePower.allPartIds());
        ServerLevel home = helper.getLevel();
        ServerLevel away = home.getServer().getLevel(
                home.dimension().equals(Level.NETHER) ? Level.OVERWORLD : Level.NETHER);
        Vec3 place = author.player.position();
        author.stand(home, place.add(400, 0, 0));
        var near = author.inscribe("no_teleport", Scope.AREA, 16);
        author.stand(away, place);
        var far = author.inscribe("no_teleport", Scope.AREA, 16);
        var whole = author.inscribe("no_pvp", Scope.DIMENSION, 0);
        stranger.stand(away, place);
        var foreign = stranger.inscribe("no_teleport", Scope.AREA, 16);
        author.stand(home, place);
        var own = List.of(near, far, whole);

        author.summon();
        helper.assertTrue(new TwohOverwriteRuntime().openPage(author.player), "Could not open the page");
        var page = author.pages.getLast();
        for (var zone : own) {
            helper.assertTrue(page.world().zones().stream().map(WorldZone::id).filter(id -> id == zone.id()).count() == 1
                            && page.world().restores().stream().anyMatch(row -> row.zoneId() == zone.id()
                                    && row.status() == Code.OK && row.price() == 0 && row.active() == (zone == near)
                                    && zone.dimension().location().equals(row.dimension())),
                    "His own inscription in " + zone.dimension().location() + " must stand once in the list, free to undo");
        }
        helper.assertTrue(page.world().zones().stream().noneMatch(row -> row.id() == foreign.id()),
                "Another author's rule of another dimension does not belong in his list");

        long souls = TwohSoulEnergy.get(author.player);
        for (var zone : own) {
            var end = author.undo(page, zone);
            helper.assertTrue(end.phase() == ChargePhase.END && end.requiredTicks() == 0 && end.results().size() == 1
                            && end.results().getFirst().code() == ResultCode.SUCCESS && !author.holds(zone),
                    "Undoing his own inscription must need no block inside its zone: " + end);
        }
        helper.assertValueEqual(TwohSoulEnergy.get(author.player), souls, "Undoing his own inscriptions must be free");
        helper.assertTrue(stranger.holds(foreign), "Undoing his own rules must leave another author's rule alone");
        helper.succeed();
    }

    /** The approved table: two at once from the start, six with the ears, any number with the whole corpse. */
    @GameTest(template = "empty", batch = BATCH)
    public static void theSaintsCorpseDecidesHowManyRulesStandAtOnce(GameTestHelper helper) {
        helper.assertTrue(TwohCorpseLimits.restrictionsEnabled(), "The test server must enforce the Saint's Corpse");
        var none = new Author(helper, Set.of());
        for (int index = 0; index < 2; index++) none.cast("no_teleport", Scope.AREA, Form.HELD, 16);
        helper.assertValueEqual(none.quote("no_teleport", Scope.AREA, Form.HELD, 16), Code.LIMIT_REACHED,
                "A third rule without a part");

        var ears = new Author(helper, Set.of(TwohCorpseLimits.part("ears")));
        for (int index = 0; index < 6; index++) ears.inscribe("no_teleport", Scope.AREA, 16);
        helper.assertValueEqual(ears.quote("no_teleport", Scope.AREA, Form.INSCRIBED, 16), Code.LIMIT_REACHED,
                "A seventh rule with the ears");

        var whole = new Author(helper, CorpsePower.allPartIds());
        for (int index = 0; index < 40; index++) whole.inscribe("no_teleport", Scope.AREA, 16);
        for (int index = 0; index < 12; index++) whole.inscribe("no_explosion_grief", Scope.UNIVERSE, 0);
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void timeFlowFieldsStandInTheSameNumber(GameTestHelper helper) {
        helper.assertTrue(TwohCorpseLimits.restrictionsEnabled(), "The test server must enforce the Saint's Corpse");
        var none = new Author(helper, Set.of());
        for (int index = 0; index < 2; index++) none.slow(index);
        helper.assertValueEqual(none.slowQuote(2), Code.LIMIT_REACHED, "A third time flow without a part");

        var ears = new Author(helper, Set.of(TwohCorpseLimits.part("ears")));
        for (int index = 0; index < 6; index++) ears.slow(index);
        helper.assertValueEqual(ears.slowQuote(6), Code.LIMIT_REACHED, "A seventh time flow with the ears");

        var whole = new Author(helper, CorpsePower.allPartIds());
        for (int index = 0; index < 40; index++) whole.slow(index);
        helper.succeed();
    }

    private static final class Author {
        private final GameTestHelper helper;
        private final TwohMockPlayer player;
        private final List<OverwritePagePayload> pages = new ArrayList<>();
        private final List<OverwriteChargeV2Payload> charges = new ArrayList<>();

        Author(GameTestHelper helper, Set<ResourceLocation> parts) {
            this.helper = helper;
            player = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    if (custom.payload() instanceof OverwritePagePayload page) pages.add(page);
                    if (custom.payload() instanceof OverwriteChargeV2Payload charge) charges.add(charge);
                }
            });
            NetworkRegistry.configureMockConnection(player.connection.getConnection());
            helper.testInfo.addListener(new GameTestListener() {
                private void cleanup() {
                    TwohWorldRules.allZones(player.server).stream()
                            .filter(zone -> zone.owner().equals(player.getUUID()))
                            .forEach(zone -> TwohWorldRules.remove(player.server, zone.id()));
                    TwohTimeFlow.rows(player).forEach(row -> TwohTimeFlow.stop(player, row.id()));
                }
                @Override public void testStructureLoaded(GameTestInfo info) {}
                @Override public void testPassed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
                @Override public void testFailed(GameTestInfo info, GameTestRunner runner) { cleanup(); }
                @Override public void testAddedForRerun(GameTestInfo previous, GameTestInfo next, GameTestRunner runner) {}
            });
            PowerClass.STAND.attachGet(player).setStand(TheWorldOverHeavenAddon.TWOH.get());
            give(parts);
            TwohSoulEnergy.set(player, 50_000_000L);
        }

        @SuppressWarnings("unchecked")
        private void give(Set<ResourceLocation> parts) {
            if (!parts.isEmpty()) {
                var absorbed = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(
                        ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse"));
                player.setData(absorbed, parts);
            }
            player.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
            helper.assertValueEqual(CorpsePower.partIds(player), parts, "The author's corpse parts");
        }

        void stand(ServerLevel level, Vec3 place) {
            player.setServerLevel(level);
            player.setPos(place);
        }

        void summon() {
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(player);
            helper.assertTrue(type.summon(player, power), "Could not summon The World Over Heaven");
            power.getSummonedStandEntity().setXRot(-90);
            player.setXRot(-90);
        }

        WorldRuleZone cast(String rule, Scope scope, Form form, int radius) {
            var cast = TwohWorldRules.cast(player, new Request(TheWorldOverHeavenAddon.id(rule), "", scope, form, radius));
            helper.assertTrue(cast.success() && cast.zone() != null, "Could not write " + rule + " with "
                    + TwohWorldRules.ownedCount(player.server, player.getUUID()) + " rules standing: " + cast);
            return cast.zone();
        }

        WorldRuleZone inscribe(String rule, Scope scope, int radius) {
            return cast(rule, scope, Form.INSCRIBED, radius);
        }

        Code quote(String rule, Scope scope, Form form, int radius) {
            return TwohWorldRules.quote(player, new Request(TheWorldOverHeavenAddon.id(rule), "", scope, form, radius))
                    .status();
        }

        private TwohTimeFlow.Selection flow(int index) {
            var spec = new TimeFlowSpec(Scope.AREA, 1, 0.5F, TimeFlowSpec.Thought.DISABLED, Map.of(), Map.of());
            var here = player.chunkPosition();
            return new TwohTimeFlow.Selection(spec, player.serverLevel().dimension(),
                    new ChunkPos(here.x + 4 * index, here.z), null);
        }

        Code slowQuote(int index) {
            return TwohTimeFlow.quote(player, flow(index)).code();
        }

        void slow(int index) {
            var selection = flow(index);
            var quote = TwohTimeFlow.quote(player, selection);
            helper.assertTrue(quote.code() == Code.OK && TwohTimeFlow.install(player, selection, quote),
                    "Could not write a time flow with " + TwohTimeFlow.rows(player).size() + " standing: " + quote);
        }

        boolean holds(WorldRuleZone zone) {
            return TwohWorldRules.allZones(player.server).stream().anyMatch(stored -> stored.id() == zone.id());
        }

        OverwriteChargeV2Payload undo(OverwritePagePayload page, WorldRuleZone zone) {
            int place = page.world().zones().stream().map(WorldZone::id).toList().indexOf(zone.id());
            int sent = charges.size();
            var operation = new Operation(OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("restore_truth")),
                    TargetMode.WORLD, 0, -1, -1, false, null, page.world().zoneRow(place));
            TwohOverwriteWrites.arm(player, new OverwriteClientPayloads.Arm(page.nonce(), HERE, operation, -1));
            helper.assertTrue(charges.size() == sent + 1, "Pressing undo must answer at once");
            return charges.getLast();
        }
    }
}
