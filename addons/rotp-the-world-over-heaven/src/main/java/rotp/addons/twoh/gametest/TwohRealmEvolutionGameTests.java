package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.net.RealmFxPayload.CopyPhase;
import rotp.addons.twoh.net.RealmFxPayload.Phase;
import rotp.addons.twoh.realm.RealmEvolution;
import rotp.addons.twoh.realm.RealmHomeField;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.AbilityId;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmEvolutionGameTests {
    private static final String D4C = "rotp_d4c";
    private static final ResourceLocation ABSORBED = d4cId("absorbed_saint_corpse");
    private static final ResourceLocation HELD = d4cId("held_saint_corpse");
    private static final ResourceLocation HEART = d4cId("saint_corpse_heart");
    private static final Set<ResourceLocation> ONE_PART = Set.of(HEART);
    private static final Set<ResourceLocation> FOUR_PARTS = Set.of(HEART, d4cId("saint_corpse_head"),
            d4cId("saint_corpse_left_eye"), d4cId("saint_corpse_right_eye"));
    // two to the power of what so many parts count for: 1.25, 4.7, 9.449250694, 10.011750694
    private static final double ONE_PART_REGEN = 2.378414;
    private static final double FOUR_PARTS_REGEN = 25.992077;
    private static final double TEN_PARTS_REGEN = 699.049445;
    private static final double WHOLE_CORPSE_REGEN = 1032.374498;
    private static final ResourceLocation PASSIVE_TICKS = TheWorldOverHeavenAddon.id("soul_passive_ticks");
    private static final String COPY_REFUSAL = "rotp_twoh.realm.copy_requires_absorbed_corpse";
    // The GameTest ticker sees the preceding ServerTickEvent.Post.
    private static final int OPEN_SAMPLE = 27;

    private TwohRealmEvolutionGameTests() {}

    @GameTest(template = "empty", batch = "twoh_a59_ordinary", timeoutTicks = 60)
    public static void a59NoAbsorptionVariationOpensOrdinaryHeaven(GameTestHelper helper) throws IOException {
        if (!hasExpectedD4c(helper, true, "A59_N0_ORDINARY_REALM")) return;
        var scene = new Scene(helper);
        var caster = scene.caster;
        AttachmentType<Set<ResourceLocation>> absorbed = attachment(helper, ABSORBED);
        var held = TwohRealmEvolutionGameTests.<Set<ResourceLocation>>attachment(helper, HELD);
        caster.setData(held, ONE_PART);
        helper.assertTrue(!caster.hasData(absorbed) && RealmEvolution.absorbedParts(caster) == 0,
                "A59_CARRIED_PART_MUST_NOT_EVOLVE_HEAVEN");

        RealmArrivalFixtures.warmNextCast(caster);
        scene.pressVariation();
        helper.assertTrue(TwohRealm.realityCopyProgress(caster).isEmpty(), "A59_N0_STARTED_COPY");
        helper.assertValueEqual(scene.overlays, List.of(COPY_REFUSAL), "A59_N0_VARIATION_ACTION_BAR");
        scene.assertEvolutionCue(Phase.CAST, false);

        helper.runAfterDelay(8, () -> {
            caster.setData(absorbed, ONE_PART);
            helper.assertValueEqual(RealmEvolution.absorbedParts(caster), 1, "A59_ABSORBED_DURING_CAST");
        });
        helper.runAfterDelay(OPEN_SAMPLE, () -> {
            helper.assertTrue(caster.level() == scene.heaven && TwohRealm.isInOwnRealm(caster),
                    "A59_N0_VARIATION_DID_NOT_OPEN_ORDINARY_HEAVEN");
            helper.assertTrue(TwohRealm.realityCopyProgress(caster).isEmpty()
                            && scene.cues.stream().noneMatch(cue -> cue.stage() == Phase.COPY),
                    "A59_N0_VARIATION_EXPOSED_COPY");
            scene.assertEvolutionCue(Phase.SESSION, false);
            LogUtils.getLogger().info("A59_N0_ORDINARY_REALM opening and session kept the unevolved cast state");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_a59_copy")
    public static void a59OneAbsorbedPartPermitsRealityCopy(GameTestHelper helper) throws IOException {
        if (!hasExpectedD4c(helper, true, "A59_N1_COPY_START")) return;
        var scene = new Scene(helper);
        var caster = scene.caster;
        caster.setData(attachment(helper, ABSORBED), ONE_PART);
        helper.assertValueEqual(RealmEvolution.absorbedParts(caster), 1, "A59_N1_ABSORBED_PART");
        scene.previousCopySettings = TwohRealm.configureRealityCopy(() -> new TwohRealm.CopySettings(2, 2, 3, 8));

        scene.pressVariation();
        var copy = TwohRealm.realityCopyProgress(caster).orElse(null);
        helper.assertTrue(copy != null && copy.phase() == CopyPhase.START && copy.processed() == 0
                        && copy.sourceCenter().equals(caster.blockPosition())
                        && copy.sourceDimension().equals(caster.level().dimension().location()),
                "A59_N1_VARIATION_DID_NOT_START_NATIVE_COPY");
        helper.assertTrue(!scene.overlays.contains(COPY_REFUSAL), "A59_N1_VARIATION_WAS_REFUSED");
        LogUtils.getLogger().info("A59_N1_COPY_START one absorbed part admitted a native Reality Copy job");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a59_regen")
    public static void a59HomeFieldRegenTracksAbsorbedParts(GameTestHelper helper) throws IOException {
        if (!hasExpectedD4c(helper, true, "A59_LIVE_REGEN_N1_N4")) return;
        var scene = new Scene(helper);
        var caster = scene.caster;
        var guest = scene.player(new Vec3(3.5, 6, 0.5), packet -> {});
        scene.giveTwoh(guest);
        AttachmentType<Set<ResourceLocation>> absorbed = attachment(helper, ABSORBED);
        caster.setData(absorbed, ONE_PART);
        guest.setData(absorbed, FOUR_PARTS);
        helper.assertValueEqual(RealmHomeField.soulRegenFactor(caster), 1.0, "A59_REGEN_OUTSIDE_OWN_REALM");
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster, guest), 45), "A59_REGEN_FIXTURE_COULD_NOT_OPEN");
        var session = TwohRealm.ownSessionId(caster);
        helper.assertTrue(session.isPresent() && TwohRealm.isInsideOwnRealm(caster, guest),
                "A59_REGEN_FIXTURE_DID_NOT_ADMIT_OWNER_AND_GUEST");
        scene.assertEvolutionCue(Phase.SESSION, true);
        helper.assertValueEqual(RealmHomeField.soulRegenFactor(guest), 1.0, "A59_REGEN_LEAKED_TO_GUEST");
        double base = TwohRealm.settings().soulRegenFactor();

        assertRate(helper, caster, base * ONE_PART_REGEN, "A59_N1_HOME_FIELD_RATE");
        assertPassiveSettlement(helper, caster, base * ONE_PART_REGEN, "A59_N1_SETTLEMENT");
        caster.setData(absorbed, FOUR_PARTS);
        helper.assertValueEqual(RealmEvolution.absorbedParts(caster), 4, "A59_N4_ABSORBED_PARTS");
        helper.assertValueEqual(TwohRealm.ownSessionId(caster), session, "A59_REGEN_SAME_SESSION");
        assertRate(helper, caster, base * FOUR_PARTS_REGEN, "A59_N4_HOME_FIELD_RATE");
        assertPassiveSettlement(helper, caster, base * FOUR_PARTS_REGEN, "A59_N4_SETTLEMENT");

        var full = TwohCorpsePartIdsGameTests.FULL_CORPSE;
        var ten = new HashSet<>(full);
        ten.remove(d4cId("saint_corpse_right_eye"));
        caster.setData(TwohRealmEvolutionGameTests.<Set<ResourceLocation>>attachment(helper, HELD), full);
        caster.setData(absorbed, Set.copyOf(ten));
        helper.assertValueEqual(RealmEvolution.absorbedParts(caster), 10, "A59_N10_WITH_ELEVEN_HELD");
        assertRate(helper, caster, base * TEN_PARTS_REGEN, "A59_N10_HOME_FIELD_RATE");
        caster.setData(absorbed, full);
        helper.assertValueEqual(RealmEvolution.absorbedParts(caster), 11, "A59_N11_ABSORBED_PARTS");
        assertRate(helper, caster, base * WHOLE_CORPSE_REGEN, "A59_N11_HOME_FIELD_RATE");

        var prior = RealmEvolution.configure(() -> true, () -> 1.0);
        try {
            helper.assertValueEqual(RealmHomeField.soulRegenFactor(caster), base, "A59_BASE_ONE_REMOVES_BONUS");
            caster.removeData(absorbed);
            RealmEvolution.configure(() -> false, () -> 2.0);
            helper.assertValueEqual(RealmEvolution.absorbedParts(caster), 11, "A59_UNLOCKS_DISABLED_EVERY_PART");
            assertRate(helper, caster, base * WHOLE_CORPSE_REGEN, "A59_UNLOCKS_DISABLED_RATE");
        } finally {
            RealmEvolution.configure(prior.corpseUnlocks(), prior.regenBase());
        }
        LogUtils.getLogger().info("A59_LIVE_REGEN_N1_N4 passive souls settled at x2.38 and x26 in the same session");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a59_without_d4c")
    public static void a59WithoutD4CTreatsCorpseAsComplete(GameTestHelper helper) throws IOException {
        if (!hasExpectedD4c(helper, false, "A59_NO_D4C_N11")) return;
        var scene = new Scene(helper);
        var caster = scene.caster;
        helper.assertValueEqual(RealmEvolution.absorbedParts(caster), 11, "A59_NO_D4C_EVERY_PART");
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 45) && TwohRealm.isInOwnRealm(caster),
                "A59_NO_D4C_FIXTURE_COULD_NOT_OPEN");
        scene.assertEvolutionCue(Phase.SESSION, true);
        assertRate(helper, caster, TwohRealm.settings().soulRegenFactor() * WHOLE_CORPSE_REGEN, "A59_NO_D4C_HOME_FIELD_RATE");
        LogUtils.getLogger().info("A59_NO_D4C_N11 absent D4C opened evolved Heaven with the x1032 bonus");
        helper.succeed();
    }

    private static boolean hasExpectedD4c(GameTestHelper helper, boolean expected, String witness) {
        boolean loaded = ModList.get().isLoaded(D4C);
        helper.assertValueEqual(NeoForgeRegistries.ATTACHMENT_TYPES.containsKey(ABSORBED), loaded,
                "A59_NATIVE_D4C_ABSORPTION_REGISTRATION");
        if (loaded == expected) return true;
        LogUtils.getLogger().info("A59_SKIP {} requires D4C loaded={}", witness, expected);
        helper.succeed();
        return false;
    }

    private static void assertRate(GameTestHelper helper, ServerPlayer caster, double expected, String label) {
        double rate = RealmHomeField.soulRegenFactor(caster);
        helper.assertTrue(Math.abs(rate - expected) < 1.0E-6 * expected, label + ": " + rate + ", expected " + expected);
    }

    private static void assertPassiveSettlement(GameTestHelper helper, ServerPlayer caster, double rate, String label) {
        AttachmentType<Double> passive = attachment(helper, PASSIVE_TICKS);
        double interval = passiveInterval(caster);
        long award = Math.round(TwohConfig.value(TwohConfig.SOUL_GAIN_MULTIPLIER));
        helper.assertTrue(interval > rate + 1.0 && award > 0, "A59_PASSIVE_FIXTURE_CANNOT_MEASURE_RATE");
        long soulsBefore = TwohSoulEnergy.get(caster);

        caster.setData(passive, interval - rate - 1.0);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(caster));
        helper.assertValueEqual(TwohSoulEnergy.get(caster), soulsBefore, label + "_EARLY");
        // D4C may update its held publication after the first PlayerTickEvent, before the next award.
        // The rate is no round number: a hair more than what is left, so that the sum reaches the interval.
        caster.setData(passive, passiveInterval(caster) - rate * (1 - 1.0E-5));
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(caster));
        helper.assertValueEqual(TwohSoulEnergy.get(caster), soulsBefore + award, label + "_ON_TIME");
    }

    private static long passiveInterval(ServerPlayer caster) {
        return TwohCorpsePower.of(caster).passiveSoulIntervalTicks(
                20L * TwohConfig.value(TwohConfig.SOUL_PASSIVE_INTERVAL_SECONDS));
    }

    private static ResourceLocation d4cId(String path) {
        return ResourceLocation.fromNamespaceAndPath(D4C, path);
    }

    @SuppressWarnings("unchecked")
    private static <T> AttachmentType<T> attachment(GameTestHelper helper, ResourceLocation id) {
        var type = NeoForgeRegistries.ATTACHMENT_TYPES.get(id);
        helper.assertTrue(type != null, "A59_MISSING_NATIVE_ATTACHMENT " + id);
        return (AttachmentType<T>) type;
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel heaven;
        private final TwohMockPlayer caster;
        private final List<RealmFxPayload> cues = new ArrayList<>();
        private final List<String> overlays = new ArrayList<>();
        private Supplier<TwohRealm.CopySettings> previousCopySettings;

        private Scene(GameTestHelper helper) throws IOException {
            this.helper = helper;
            heaven = TwohRealmGameTests.heavenLevel(helper.getLevel());
            helper.testInfo.addListener(this);
            caster = player(new Vec3(0.5, 6, 0.5), this::record);
            // This embedded mock has no client negotiation. Advertise its realm cue channel locally.
            NetworkRegistry.onMinecraftRegister(caster.connection.getConnection(), Set.of(RealmFxPayload.TYPE.id()));
            helper.assertTrue(caster.connection.hasChannel(RealmFxPayload.TYPE), "A59_FIXTURE_REALM_CHANNEL_MISSING");
            var power = giveTwoh(caster);
            helper.assertTrue(power.getPowerType().summon(caster, power), "A59_FIXTURE_COULD_NOT_SUMMON_TWOH");
            power.setStamina(power.getMaxStamina());
        }

        private TwohMockPlayer player(Vec3 position, Consumer<Packet<?>> recorder) {
            var player = new TwohMockPlayer(helper, recorder);
            player.setPos(helper.absoluteVec(position));
            player.setNoGravity(true);
            var source = helper.getLevel();
            source.addNewPlayer(player);
            helper.assertTrue(source.getEntity(player.getUUID()) == player, "A59_FIXTURE_PLAYER_UNTRACKED");
            return player;
        }

        private StandPower giveTwoh(ServerPlayer player) {
            var power = PowerClass.STAND.attachGet(player);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied(),
                    "A59_FIXTURE_COULD_NOT_GRANT_TWOH");
            return power;
        }

        private void pressVariation() {
            TwohSoulEnergy.set(caster, 250);
            var ability = TwohRealm.COPY_ABILITY.get().createInstance(
                    new AbilityId(PowerClass.STAND, TheWorldOverHeavenAddon.STAND_ID, TwohRealm.COPY_ABILITY_NAME));
            ability.onKeyPress(caster.level(), caster, null, InputMethod.CLICK, 0.0F, BufferingState.clickOnly());
        }

        private void record(Packet<?> packet) {
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof RealmFxPayload cue) {
                cues.add(cue);
            }
            if (packet instanceof ClientboundSystemChatPacket chat && chat.overlay()
                    && chat.content().getContents() instanceof TranslatableContents message) {
                overlays.add(message.getKey());
            }
        }

        private void assertEvolutionCue(Phase phase, boolean evolved) {
            var cue = cues.stream().filter(candidate -> candidate.stage() == phase).findFirst().orElse(null);
            helper.assertTrue(cue != null && cue.evolved() == evolved, "A59_EVOLUTION_CUE " + phase + " " + evolved);
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                RealmFxPayload.STREAM_CODEC.encode(buffer, cue);
                var decoded = RealmFxPayload.STREAM_CODEC.decode(buffer);
                helper.assertTrue(cue.equals(decoded) && !buffer.isReadable(), "A59_EVOLUTION_CODEC " + phase);
            } finally {
                buffer.release();
            }
        }

        private void cleanup() {
            try {
                if (caster != null && !RealmService.back(caster)) {
                    NeoForge.EVENT_BUS.post(new PlayerLoggedOutEvent(caster));
                }
            } finally {
                if (previousCopySettings != null) TwohRealm.configureRealityCopy(previousCopySettings);
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { cleanup(); }
    }
}
