package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwritePageUpdatePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.ChargePhase;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.ResultCode;
import rotp.addons.twoh.net.OverwriteWire.SessionNonce;
import rotp.addons.twoh.net.OverwriteWire.StandRow;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.net.OverwriteWire.TargetRef;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.addons.twoh.overwrite.stand.StandOverwrites;
import rotp.addons.twoh.selfoverwrite.SelfOverwriteAct;
import rotp.core.api.power.AbilityRefusals;
import rotp.core.init.ModDamageTypes;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;
import rotp.core.util.functions.DamageUtil;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohStandSealRuntimeGameTests {
    private static final String BATCH = "twoh_stand_seal_runtime";
    private static final long INITIAL_SOULS = 2_000;
    private static final long SEAL_PRICE = 150;

    private TwohStandSealRuntimeGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void standSealPageQuotesAndSettlesExactLock(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var page = scene.open();
            var others = markedStands(page.stands());
            helper.assertTrue(others.size() == 1, "R5_ONE_STAND_ROW");
            var row = others.getFirst();
            var ref = new TargetRef(TargetKind.STAND, row.row());
            helper.assertTrue(row.standId().equals(ModStands.THE_WORLD.getId()) && row.summoned()
                            && row.standEntityId() == scene.power.getSummonedStandEntity().getId()
                            && row.userName().getString().equals(scene.target.getDisplayName().getString())
                            && row.resolveLevel() == scene.power.getResolveLevel()
                            && row.maxResolveLevel() == scene.power.getMaxResolveLevel(),
                    "R5_STAND_ROW_CARRIES_NATIVE_IDENTITY");
            helper.assertTrue(!refused(scene.power, "time_stop"), "R5_UNSEALED_BASELINE");

            scene.arm(SessionNonce.from(UUID.randomUUID()), ref);
            var forged = new TargetRef(TargetKind.STAND, row.row() + 1);
            scene.arm(page.nonce(), forged);
            helper.assertTrue(StandOverwrites.records(scene.target).isEmpty()
                            && TwohSoulEnergy.get(scene.author) == INITIAL_SOULS,
                    "R5_FORGED_NONCE_OR_UNISSUED_STAND_ROW_CANNOT_WRITE");

            var selection = new OverwriteQuotes.Selection(ref, scene.seal);
            TwohOverwriteChecks.quoteOperations(scene.author,
                    new OverwriteQuotes.Request(page.nonce(), 11, List.of(selection)));
            var reply = scene.last(OverwriteQuotes.Reply.class);
            // With the right eye alone the seal ends by itself, and the page is told when.
            long sealTicks = TwohCorpseLimits.restrictionsEnabled() ? 1_200 : 0;
            var timed = sealTicks > 0 ? new OverwriteQuotes.Detail(null, sealTicks, 0, Map.of(), null, Map.of()) : null;
            helper.assertTrue(reply.nonce().equals(page.nonce()) && reply.requestId() == 11
                            && reply.quotes().equals(List.of(new OverwriteQuotes.Quote(selection, Code.OK, SEAL_PRICE, timed)))
                            && StandOverwrites.records(scene.target).isEmpty()
                            && TwohSoulEnergy.get(scene.author) == INITIAL_SOULS,
                    "R5_STAND_SEAL_QUOTE_WITHOUT_PAYMENT");

            scene.power.getPowerType().forceUnsummon(scene.target, scene.power);
            var recalled = scene.data.session.update(scene.author, scene.data);
            var recalledMarks = markedStands(recalled.stands());
            helper.assertTrue(recalled.removedStands().isEmpty() && recalledMarks.size() == 1
                            && recalledMarks.getFirst().row() == row.row()
                            && !recalledMarks.getFirst().summoned(),
                    "R5_STAND_ROW_SURVIVES_RECALL");
            var resummoned = scene.summon(scene.target, scene.power);
            var refreshed = scene.data.session.update(scene.author, scene.data);
            var refreshedMarks = markedStands(refreshed.stands());
            helper.assertTrue(resummoned.getId() != row.standEntityId() && refreshedMarks.size() == 1
                            && refreshedMarks.getFirst().row() == row.row()
                            && refreshedMarks.getFirst().standEntityId() == resummoned.getId(),
                    "R5_RECALL_REUSES_ROW_WITH_NEW_ENTITY_ID");

            scene.settle(page.nonce(), ref, scene.seal, SEAL_PRICE);
            var records = StandOverwrites.records(scene.target);
            helper.assertTrue(records.size() == 1
                            && TwohSoulEnergy.get(scene.author) == INITIAL_SOULS - SEAL_PRICE,
                    "R5_SEAL_SUCCESS_DEBITS_ONCE");
            var written = records.getFirst();
            helper.assertTrue(written.author().equals(scene.author.getUUID())
                            && written.key().userId().equals(scene.target.getUUID())
                            && written.key().standId().equals(ModStands.THE_WORLD.getId())
                            && written.operation() == StandOverwrites.Operation.SEAL_ALL
                            && written.paidSouls() == SEAL_PRICE && written.realmBinding().isEmpty(),
                    "R5_RECORD_MATCHES_EXACT_AUTHOR_USER_STAND_AND_PRICE");
            long expectedExpiry = sealTicks > 0 ? written.created() + sealTicks : 0;
            helper.assertTrue(written.expires() == expectedExpiry, "R5_SEAL_USES_REAL_CORPSE_TIER");

            scene.runtime.releaseCharge(scene.author, true);
            helper.assertTrue(TwohSoulEnergy.get(scene.author) == INITIAL_SOULS - SEAL_PRICE
                            && StandOverwrites.records(scene.target).equals(records),
                    "R5_DUPLICATE_RELEASE_CANNOT_DEBIT_OR_REWRITE");
            for (String ability : List.of("ts_punch", "time_stop", "time_stop_blink")) {
                helper.assertTrue(refused(scene.power, ability), "R5_HOTBAR_REFUSED: " + ability);
            }
            for (String ability : List.of("punch", "barrage", "heavy_punch", "guard")) {
                helper.assertTrue(!refused(scene.power, ability), "R5_BASIC_BIND_ALLOWED: " + ability);
            }

            var saved = scene.last(OverwritePageUpdatePayload.class).stands().getFirst().states().getFirst();
            helper.assertTrue(saved.operation().equals(StandOverwrites.Operation.SEAL_ALL.id())
                            && saved.restorePrice() == 0,
                    "R5_STAND_ROW_EXPOSES_OWN_RESTORE_RECORD");
            helper.assertTrue(saved.expiresGameTime() == written.expires(),
                    "R9_STAND_ROW_EXPIRY seal");
            int restoreIndex = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("restore_truth"));
            var restoreOperation = new Operation(restoreIndex, TargetMode.CROSSHAIR, 0, -1, -1, false, null, saved.index());
            scene.settle(page.nonce(), ref, restoreOperation, 0);
            helper.assertTrue(StandOverwrites.records(scene.target).isEmpty() && !refused(scene.power, "time_stop")
                            && TwohSoulEnergy.get(scene.author) == INITIAL_SOULS - SEAL_PRICE,
                    "R5_STAND_RESTORE_REMOVES_EXACT_SEAL");
            TwohOverwriteSession.forget(scene.author, new OverwriteClientPayloads.MarkForget(page.nonce(), ref));
            var afterForget = scene.last(OverwritePageUpdatePayload.class);
            helper.assertTrue(markedStands(afterForget.stands()).isEmpty() && afterForget.removedStands().equals(List.of(ref.row())),
                    "R5_STAND_FORGET_REMOVES_ISSUED_ROW");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void standSealWriteRejectsChangedStandIdentity(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var page = scene.open();
            var others = markedStands(page.stands());
            helper.assertTrue(others.size() == 1, "R5_STALE_FIXTURE_HAS_ONE_STAND_ROW");
            var ref = new TargetRef(TargetKind.STAND, others.getFirst().row());
            var bound = Objects.requireNonNull(scene.data.session.resolve(ref));
            scene.give(scene.target, ModStands.STAR_PLATINUM.get());
            var replacement = scene.summon(scene.target, scene.power);
            scene.mark(replacement);
            var update = scene.last(OverwritePageUpdatePayload.class);
            var replacementRows = markedStands(update.stands());
            helper.assertTrue(update.removedStands().equals(List.of(ref.row()))
                            && replacementRows.size() == 1 && replacementRows.getFirst().row() != ref.row()
                            && replacementRows.getFirst().standId().equals(ModStands.STAR_PLATINUM.getId()),
                    "R5_STALE_FIXTURE_HAS_DISTINCT_REPLACEMENT_ROW");

            var order = new TwohOverwriteOrder(StandOverwrites.Operation.SEAL_ALL.id(), TargetMode.CROSSHAIR,
                    0, "", "", false, null);
            var result = TwohOverwriteWrites.write(scene.author, bound, ref, order);
            helper.assertTrue(result.target().target().equals(ref) && result.code() == ResultCode.TARGET_LOST
                            && TwohSoulEnergy.get(scene.author) == INITIAL_SOULS
                            && StandOverwrites.records(scene.target).isEmpty(),
                    "R5_STALE_STAND_LOCK_NO_DEBIT_NO_RECORD");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void standEraseArchivesAndRestoresTheOriginalStand(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var page = scene.open();
            scene.enableAllStandWrites();
            scene.power.setResolveLevel(4);
            var ref = new TargetRef(TargetKind.STAND, page.stands().getFirst().row());
            var erase = operation("stand_erase", 0, -1);
            long erasePrice = 1_440;
            scene.assertQuote(page.nonce(), ref, erase, Code.OK, erasePrice, "R7_ERASE_ORIGINAL_RESOLVE_PRICE");

            scene.settle(page.nonce(), ref, erase, erasePrice);
            helper.assertTrue(!scene.power.hasPower()
                            && TwohSoulEnergy.get(scene.author) == 20_000 - erasePrice,
                    "R7_ERASE_SETTLES_AND_DEBITS");
            var row = scene.last(OverwritePageUpdatePayload.class).stands().stream()
                    .filter(stand -> stand.row() == ref.row()).findFirst().orElse(null);
            helper.assertTrue(row != null && row.standId().equals(ModStands.THE_WORLD.getId())
                            && row.standEntityId() == -1 && row.states().size() == 1
                            && row.states().getFirst().operation().equals(StandOverwrites.Operation.STAND_ERASE.id())
                            && row.states().getFirst().restorePrice() == 0,
                    "R7_ERASE_RETAINS_AUTHORS_RESTORE_ROW");
            var record = StandOverwrites.authored(scene.author).getFirst();
            helper.assertTrue(record.expires() == 0 && row.states().getFirst().expiresGameTime() == 0,
                    "R9_STAND_ROW_EXPIRY archived erasure");
            helper.assertTrue(StandOverwrites.canRestore(scene.target, record.id()) == Code.NO_PERMISSION,
                    "R7_ERASE_PRESERVES_AUTHOR_CHECK");
            var restore = operation("restore_truth", 0, row.states().getFirst().index());
            scene.settle(page.nonce(), ref, restore, 0);
            helper.assertTrue(scene.power.getPowerType() == ModStands.THE_WORLD.get()
                            && scene.power.getResolveLevel() == 4 && StandOverwrites.records(scene.target).isEmpty()
                            && TwohSoulEnergy.get(scene.author) == 20_000 - erasePrice,
                    "R7_ERASE_RESTORE_RETURNS_ORIGINAL_POWER");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void standAwakeningChecksNativeMaximumAndChargesActualDelta(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var page = scene.open();
            scene.enableAllStandWrites();
            scene.power.setResolveLevel(2);
            var row = scene.data.session.update(scene.author, scene.data).stands().getFirst();
            var ref = new TargetRef(TargetKind.STAND, row.row());
            helper.assertTrue(row.resolveLevel() == 2 && row.maxResolveLevel() == scene.power.getMaxResolveLevel()
                            && row.maxResolveLevel() > row.resolveLevel(),
                    "R7_AWAKENING_EXPOSES_NATIVE_MAXIMUM");
            var overMaximum = operation("stand_awakening", row.maxResolveLevel() + 1, -1);
            scene.assertQuote(page.nonce(), ref, overMaximum, Code.WRONG_TARGET, -1, "R7_AWAKENING_REJECTS_ABOVE_MAX");
            var change = operation("stand_awakening", 3, -1);
            long awakeningPrice = 360;
            scene.assertQuote(page.nonce(), ref, change, Code.OK, awakeningPrice, "R7_AWAKENING_QUOTES_DELTA_TO_LEVEL_THREE");

            scene.settle(page.nonce(), ref, change, awakeningPrice);
            var written = StandOverwrites.authored(scene.author).getFirst();
            helper.assertTrue(scene.power.getResolveLevel() == 3
                            && written.operation() == StandOverwrites.Operation.STAND_AWAKENING
                            && written.paidSouls() == awakeningPrice
                            && TwohSoulEnergy.get(scene.author) == 20_000 - awakeningPrice,
                    "R7_AWAKENING_SETTLES_EXACT_NEW_LEVEL");
            var saved = scene.last(OverwritePageUpdatePayload.class).stands().getFirst().states().getFirst();
            scene.settle(page.nonce(), ref, operation("restore_truth", 0, saved.index()), 0);
            helper.assertTrue(scene.power.getResolveLevel() == 2 && StandOverwrites.authored(scene.author).isEmpty()
                            && TwohSoulEnergy.get(scene.author) == 20_000 - awakeningPrice,
                    "R7_AWAKENING_RESTORES_PREVIOUS_LEVEL");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void standOperationConfigDisablesNewStandWrites(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var page = scene.open();
            scene.enableAllStandWrites();
            var ref = new TargetRef(TargetKind.STAND, page.stands().getFirst().row());
            boolean previous = TwohConfig.allowStandOverwrite();
            try {
                TwohConfig.ALLOW_STAND_OVERWRITE.set(false);
                scene.assertQuote(page.nonce(), ref, operation("stand_erase", 0, -1), Code.DISABLED, -1,
                        "R7_STAND_CONFIG_REFUSES_ERASE");
                scene.assertQuote(page.nonce(), ref, operation("stand_awakening", 3, -1), Code.DISABLED, -1,
                        "R7_STAND_CONFIG_REFUSES_AWAKENING");
                helper.assertTrue(TwohSoulEnergy.get(scene.author) == 20_000
                                && StandOverwrites.authored(scene.author).isEmpty(),
                        "R7_DISABLED_STAND_OPERATIONS_LEAVE_STATE_UNCHANGED");
            } finally {
                TwohConfig.ALLOW_STAND_OVERWRITE.set(previous);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void ownStandAwakeningUsesSelfPriceWithoutAMark(GameTestHelper helper) {
        var scene = Scene.untilTheTestEnds(helper);
        var page = scene.open();
        scene.enableAllStandWrites();
        var own = page.stands().stream().filter(row -> row.standId().equals(TheWorldOverHeavenAddon.STAND_ID))
                .findFirst().orElse(null);
        helper.assertTrue(own != null && StandOverwriteMarks.marks(scene.author).size() == 1,
                "R7_SELF_STAND_ROW_DOES_NOT_MARK_HOLDER");
        var power = StandPower.get(scene.author);
        power.setResolveLevel(0);
        var ref = new TargetRef(TargetKind.STAND, own.row());
        var awakening = operation("stand_awakening", 1, -1);
        long awakeningPrice = 60;
        scene.assertQuote(page.nonce(), ref, awakening, Code.OK, awakeningPrice, "R7_SELF_AWAKENING_BENEFICIAL_PRICE");
        scene.assertQuote(page.nonce(), ref, operation("seal_all", 0, -1), Code.WRONG_TARGET, -1,
                "R7_SELF_STAND_DOES_NOT_ALLOW_SEAL");
        scene.arm(page.nonce(), ref, awakening);
        helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
            scene.assertSettled(ref, awakeningPrice, SelfOverwriteAct.LONG.chargeTicks());
            helper.assertTrue(power.getResolveLevel() == 1 && TwohSoulEnergy.get(scene.author) == 20_000 - awakeningPrice,
                    "R7_SELF_AWAKENING_SETTLES");
            var updated = scene.last(OverwritePageUpdatePayload.class).stands().stream()
                    .filter(row -> row.row() == ref.row()).findFirst().orElseThrow();
            scene.arm(page.nonce(), ref, operation("restore_truth", 0, updated.states().getFirst().index()));
            helper.runAfterDelay(SelfOverwriteAct.LONG.chargeTicks() + 1, () -> {
                scene.assertSettled(ref, 0, SelfOverwriteAct.LONG.chargeTicks());
                helper.assertTrue(power.getResolveLevel() == 0 && TwohSoulEnergy.get(scene.author) == 20_000 - awakeningPrice,
                        "R7_SELF_AWAKENING_RESTORES");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void aStandWriteThatChangesNothingIsFreeAndHoldingALevelCostsAHold(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var page = scene.open();
            scene.enableAllStandWrites();
            var ref = new TargetRef(TargetKind.STAND, markedStands(page.stands()).getFirst().row());
            // 50 for a hold until restored, 6 for a Stand user of 20 health
            long hold = 300;
            scene.settle(page.nonce(), ref, scene.seal, hold);
            scene.assertQuote(page.nonce(), ref, scene.seal, Code.ALREADY_EXISTS, -1, "Every ability sealed for good, once more");
            var level = operation("stand_awakening", scene.power.getResolveLevel(), -1);
            scene.assertQuote(page.nonce(), ref, level, Code.OK, hold, "The level it has already, held there");
            scene.settle(page.nonce(), ref, level, hold);
            scene.assertQuote(page.nonce(), ref, level, Code.ALREADY_EXISTS, -1, "The level that is held already");

            scene.target.setGameMode(GameType.CREATIVE);
            scene.assertQuote(page.nonce(), ref, operation("stand_erase", 0, -1), Code.PVP_OFF, -1, "The Stand of a player in creative mode");
        }
        helper.succeed();
    }

    private static List<StandRow> markedStands(List<StandRow> rows) {
        return rows.stream().filter(row -> !row.standId().equals(TheWorldOverHeavenAddon.STAND_ID)).toList();
    }

    private static Operation operation(String id, double magnitude, int recordIndex) {
        int index = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id(id));
        if (index < 0) throw new AssertionError("R7_MISSING_STAND_OPERATION: " + id);
        return new Operation(index, TargetMode.CROSSHAIR, magnitude, -1, -1, false, null, recordIndex);
    }

    private static boolean endedWith(OverwriteChargeV2Payload result, TargetRef ref, ResultCode code) {
        return result.phase() == ChargePhase.END && result.results().size() == 1
                && result.results().getFirst().target().target().equals(ref)
                && result.results().getFirst().code() == code;
    }

    private static boolean refused(StandPower power, String name) {
        var ability = Objects.requireNonNull(power.getAbility(name), name);
        return AbilityRefusals.refusal(ability, power) != null;
    }

    private static final class Scene implements AutoCloseable {
        private final List<CustomPacketPayload> packets = new ArrayList<>();
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final TwohMockPlayer author;
        private final TwohMockPlayer target;
        private final boolean previousPvp;
        private final boolean previousHostility;
        private final TwohOverwriteRuntime runtime = new TwohOverwriteRuntime();
        private final TwohOverwriteRuntime.UserState data;
        private Operation seal;
        private StandEntity attacker;
        private StandPower power;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            author = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom) {
                    packets.add(custom.payload());
                }
            });
            target = new TwohMockPlayer(helper);
            data = TwohOverwriteRuntime.state(author);
            previousPvp = level.getServer().isPvpAllowed();
            previousHostility = TwohConfig.overwriteHostileOnPlayers();
        }

        static Scene untilTheTestEnds(GameTestHelper helper) {
            var scenes = new ArrayList<Scene>();
            // before the players' own listeners, which take their Stands away
            helper.testInfo.addListener(new GameTestListener() {
                @Override public void testStructureLoaded(GameTestInfo test) {}
                @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { scenes.forEach(Scene::close); }
                @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { scenes.forEach(Scene::close); }
                @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
            });
            scenes.add(new Scene(helper));
            return scenes.getFirst();
        }

        OverwritePagePayload open() {
            level.getServer().setPvpAllowed(true);
            TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(true);
            NetworkRegistry.configureMockConnection(author.connection.getConnection());
            NetworkRegistry.configureMockConnection(target.connection.getConnection());
            target.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 1, 1))));
            level.addNewPlayer(author);
            level.addNewPlayer(target);
            attacker = summon(author, give(author, TheWorldOverHeavenAddon.TWOH.get()));
            power = give(target, ModStands.THE_WORLD.get());
            helper.assertTrue(target.getMaxHealth() == 20, "R5_FIXTURE_REQUIRES_20_MAX_HP");
            int index = OverwriteDefinitions.current().indexOf(StandOverwrites.Operation.SEAL_ALL.id());
            helper.assertTrue(index >= 0, "R5_SEAL_ALL_DEFINITION_LOADED");
            seal = new Operation(index, TargetMode.CROSSHAIR, 0, -1, -1, false, null, -1);
            if (TwohCorpseLimits.restrictionsEnabled()) {
                var rightEye = BuiltInRegistries.ITEM.get(TwohCorpseLimits.part("right_eye"));
                author.getInventory().setItem(0, new ItemStack(rightEye));
                author.tickCount = 20;
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(author));
                helper.assertTrue(CorpsePower.partIds(author).equals(Set.of(TwohCorpseLimits.part("right_eye"))),
                        "R5_RIGHT_EYE_TIER");
            }
            TwohSoulEnergy.set(author, INITIAL_SOULS);
            mark(summon(target, power));
            helper.assertTrue(runtime.openPage(author), "R5_REAL_TRUTH_PAGE_OPENED");
            return last(OverwritePagePayload.class);
        }

        StandPower give(TwohMockPlayer player, StandType stand) {
            var result = PowerClass.STAND.attachGet(player);
            result.setStand(stand);
            helper.assertTrue(result.getPowerType() == stand, "R5_FIXTURE_GIVES_STAND: " + stand.getId());
            return result;
        }

        StandEntity summon(TwohMockPlayer player, StandPower stand) {
            helper.assertTrue(stand.getPowerType().summon(player, stand), "R5_NATIVE_STAND_SUMMON");
            return Objects.requireNonNull(stand.getSummonedStandEntity());
        }

        void mark(StandEntity manifestation) {
            var source = DamageUtil.make(level, ModDamageTypes.STAND_ATTACK, attacker);
            helper.assertTrue(StandOverwriteMarks.record(author, manifestation, source), "R5_STAND_CONTACT_RECORDED");
        }

        void arm(SessionNonce nonce, TargetRef ref) {
            arm(nonce, ref, seal);
        }

        void arm(SessionNonce nonce, TargetRef ref, Operation operation) {
            TwohOverwriteWrites.arm(author, new OverwriteClientPayloads.Arm(nonce, ref, operation, -1));
        }

        void enableAllStandWrites() {
            if (TwohCorpseLimits.restrictionsEnabled()) {
                int slot = 0;
                var parts = List.of("ears", "left_eye", "head", "heart", "left_arm", "right_arm", "legs", "thorax", "spine", "right_eye");
                for (String part : parts) {
                    author.getInventory().setItem(slot++, new ItemStack(BuiltInRegistries.ITEM.get(TwohCorpseLimits.part(part))));
                }
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(author));
                helper.assertTrue(CorpsePower.hasAll(author), "R7_FIXTURE_HAS_ALL_TEN_PARTS");
            }
            TwohSoulEnergy.set(author, 20_000);
        }

        void assertQuote(SessionNonce nonce, TargetRef ref, Operation operation, Code code, long price, String reason) {
            var selection = new OverwriteQuotes.Selection(ref, operation);
            TwohOverwriteChecks.quoteOperations(author, new OverwriteQuotes.Request(nonce, 13, List.of(selection)));
            var reply = last(OverwriteQuotes.Reply.class);
            helper.assertTrue(reply.quotes().equals(List.of(new OverwriteQuotes.Quote(selection, code, price))),
                    reason + ": " + reply.quotes());
        }

        void settle(SessionNonce nonce, TargetRef ref, Operation operation, long price) {
            arm(nonce, ref, operation);
            assertSettled(ref, price, 0);
        }

        void assertSettled(TargetRef ref, long price, int chargeTicks) {
            var end = last(OverwriteChargeV2Payload.class);
            helper.assertTrue(endedWith(end, ref, ResultCode.SUCCESS) && end.cost() == price && end.requiredTicks() == chargeTicks,
                    "R7_WRITE_SETTLES_ISSUED_STAND_ROW_AT_QUOTED_PRICE: " + end);
        }

        <T extends CustomPacketPayload> T last(Class<T> type) {
            return packets.reversed().stream().filter(type::isInstance).map(type::cast).findFirst()
                    .orElseThrow(() -> new AssertionError("R5_MISSING_RUNTIME_PAYLOAD: " + type.getSimpleName()));
        }

        @Override
        public void close() {
            try {
                for (var record : StandOverwrites.authored(author)) {
                    StandOverwrites.restore(author, record.id());
                }
                TwohOverwriteRuntime.clear(author);
                StandOverwriteMarks.clear(author);
                OverwriteMarks.clear(author);
                for (var player : List.of(author, target)) {
                    var stand = StandPower.get(player);
                    if (stand != null) {
                        stand.setStand(null);
                    }
                }
            } finally {
                level.getServer().setPvpAllowed(previousPvp);
                TwohConfig.OVERWRITE_HOSTILE_ON_PLAYERS.set(previousHostility);
            }
        }
    }
}
