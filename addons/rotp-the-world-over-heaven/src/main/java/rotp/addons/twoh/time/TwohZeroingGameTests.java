package rotp.addons.twoh.time;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohMockPlayer;
import rotp.addons.twoh.TwohRealmGameTests;
import rotp.addons.twoh.overwrite.LivingOverwriteHandlers;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.addons.twoh.overwrite.StandNegation;
import rotp.core.api.stand.WorldStateExemptions;
import rotp.core.api.stand.ZeroingAbilities;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohZeroingGameTests {
    private static final Set<UUID> ZEROERS = new HashSet<>();

    static {
        WorldStateExemptions.register(TheWorldOverHeavenAddon.id("zeroing_gametest"), entity -> ZEROERS.contains(entity.getUUID()));
    }

    private TwohZeroingGameTests() {}

    @GameTest(template = "empty", batch = "twoh_zeroing")
    public static void o78ManualZeroingRestoresOnlyOwnLivingRecord(GameTestHelper test) {
        try (var author = new TestPlayer(test); var zeroer = new TestPlayer(test)) {
            var bystander = test.spawn(EntityType.COW, new BlockPos(2, 1, 2));
            var area = new AABB(test.absolutePos(new BlockPos(0, 0, 0))).inflate(6);
            var writer = author.getUUID();
            var notices = new ArrayList<Map<UUID, TwohZeroing.Outcome>>();
            try {
                addResistance(test, author, zeroer);
                addResistance(test, author, bystander);
                ZEROERS.add(zeroer.getUUID());
                TwohMockPlayer.holdParts(zeroer, 1);
                var hooks = new TwohZeroing.Hooks(event -> {
                    test.assertTrue(event.getUser() == zeroer && event.getRegion().equals(area),
                            "The mark route did not receive the completed zeroer's exact region");
                    return Map.of(writer, 2);
                }, event -> {
                    test.assertTrue(event.getLevel() == test.getLevel() && event.getRegion().equals(area),
                            "Released skills did not receive the exact level and region");
                    return Set.of(writer);
                }, user -> Optional.of(writer), user -> false, user -> {
                    test.assertTrue(user == zeroer, "Special restoration used a different target");
                    return Map.of(writer, 2);
                }, (event, outcomes) -> notices.add(outcomes));

                TwohZeroing.onZeroing(new ZeroingEvent(zeroer, test.getLevel(), area, false), hooks);

                test.assertTrue(OverwriteStates.records(zeroer).isEmpty() && !zeroer.hasEffect(MobEffects.DAMAGE_RESISTANCE),
                        "The manual zeroing did not restore its own live state");
                test.assertTrue(OverwriteStates.records(bystander).size() == 1
                        && bystander.hasEffect(MobEffects.DAMAGE_RESISTANCE), "A bystander's own overwrite was restored");
                test.assertTrue(notices.equals(List.of(Map.of(writer, new TwohZeroing.Outcome(2, true, true, 3)))),
                        "The writer did not receive one combined zeroing outcome");
                test.succeed();
            } finally {
                ZEROERS.remove(zeroer.getUUID());
                restoreFixture(zeroer);
                restoreFixture(bystander);
            }
        }
    }

    @GameTest(template = "empty", batch = "twoh_zeroing")
    public static void o78SealedAndAutomaticZeroingKeepOwnRecord(GameTestHelper test) {
        try (var author = new TestPlayer(test); var zeroer = new TestPlayer(test)) {
            var writer = author.getUUID();
            var region = new AABB(test.absolutePos(new BlockPos(0, 0, 0))).inflate(6);
            var sealed = new AtomicBoolean(true);
            var notices = new ArrayList<Map<UUID, TwohZeroing.Outcome>>();
            TwohMockPlayer.holdParts(zeroer, 1);
            var hooks = new TwohZeroing.Hooks(event -> Map.of(writer, 1), event -> Set.of(),
                    user -> Optional.empty(), user -> sealed.get(), user -> Map.of(writer, 1),
                    (event, outcomes) -> notices.add(outcomes));
            try {
                addResistance(test, author, zeroer);
                ZEROERS.add(zeroer.getUUID());
                TwohZeroing.onZeroing(new ZeroingEvent(zeroer, test.getLevel(), region, false), hooks);
                test.assertTrue(OverwriteStates.records(zeroer).size() == 1 && notices.isEmpty(),
                        "A refused zeroing reached the restore or area routes");

                sealed.set(false);
                TwohZeroing.onZeroing(new ZeroingEvent(zeroer, test.getLevel(), region, true), hooks);
                test.assertTrue(OverwriteStates.records(zeroer).size() == 1 && zeroer.hasEffect(MobEffects.DAMAGE_RESISTANCE)
                        && notices.equals(List.of(Map.of(writer, new TwohZeroing.Outcome(1, false, false, 0)))),
                        "An automatic zeroing removed a self record or lost the area notification");

                ZEROERS.remove(zeroer.getUUID());
                TwohZeroing.onZeroing(new ZeroingEvent(zeroer, test.getLevel(), region, false), hooks);
                test.assertTrue(OverwriteStates.records(zeroer).size() == 1 && notices.size() == 1,
                        "A nonzeroer's event changed world state");
                test.succeed();
            } finally {
                ZEROERS.remove(zeroer.getUUID());
                restoreFixture(zeroer);
            }
        }
    }

    @GameTest(template = "empty", batch = "twoh_zeroing")
    public static void c7ManualZeroingKeepsBlockingLivingRecords(GameTestHelper test) {
        var standId = ModStands.THE_WORLD.getId();
        ZeroingAbilities.register(standId, "time_stop");
        try (var author = new TestPlayer(test); var zeroer = new TestPlayer(test)) {
            var power = PowerClass.STAND.attachGet(zeroer);
            var region = new AABB(test.absolutePos(new BlockPos(0, 0, 0))).inflate(6);
            var notices = new ArrayList<Map<UUID, TwohZeroing.Outcome>>();
            // Admit the completed event so this test exercises the living-record filter.
            TwohMockPlayer.holdParts(zeroer, 1);
            var hooks = new TwohZeroing.Hooks(event -> Map.of(), event -> Set.of(),
                    user -> Optional.empty(), user -> false, user -> Map.of(),
                    (event, outcomes) -> notices.add(outcomes));
            try {
                power.setStand(ModStands.THE_WORLD.get());
                var zeroing = power.getAbility("time_stop");
                var unrelated = power.getAbility("ts_punch");
                test.assertTrue(zeroing != null && unrelated != null, "Fixture could not install The World's moveset");
                ZEROERS.add(zeroer.getUUID());

                var seal = Objects.requireNonNull(OverwriteDefinitions.current().operation(
                        TheWorldOverHeavenAddon.id("seal_ability")));
                // Check the unrelated seal first because the base corpse limit allows one active skill seal.
                var unrelatedKey = standId.withSuffix("/ts_punch").toString();
                test.assertTrue(LivingOverwriteHandlers.apply(zeroer, zeroer, seal, unrelatedKey, 0, null, 600)
                        && StandNegation.sealed(zeroer, unrelated), "Fixture could not activate the unrelated skill seal");
                TwohZeroing.onZeroing(new ZeroingEvent(zeroer, test.getLevel(), region, false), hooks);
                test.assertTrue(OverwriteStates.records(zeroer).isEmpty()
                        && notices.equals(List.of(Map.of(zeroer.getUUID(), new TwohZeroing.Outcome(0, false, false, 1)))),
                        "C7_UNRELATED_SEAL_NOT_RESTORED. Zeroing should restore the unrelated seal and credit its writer");
                notices.clear();

                var zeroingKey = standId.withSuffix("/time_stop").toString();
                test.assertTrue(LivingOverwriteHandlers.apply(zeroer, zeroer, seal, zeroingKey, 0, null, 600)
                        && StandNegation.sealed(zeroer, zeroing), "Fixture could not activate the exact zeroing seal");
                var ban = Objects.requireNonNull(OverwriteDefinitions.current().operation(
                        TheWorldOverHeavenAddon.id("will_forbid")));
                test.assertTrue(LivingOverwriteHandlers.apply(zeroer, zeroer, ban, "stand", 0, null, 1200)
                        && LivingOverwriteHandlers.blocksZeroing(zeroer, "time_stop"),
                        "Fixture could not activate the Stand ban");
                var blockingRecords = OverwriteStates.records(zeroer);
                test.assertTrue(blockingRecords.size() == 2, "Fixture did not keep both blocking records active");
                addResistance(test, author, zeroer);

                TwohZeroing.onZeroing(new ZeroingEvent(zeroer, test.getLevel(), region, false), hooks);
                var remainingRecords = OverwriteStates.records(zeroer);
                test.assertTrue(remainingRecords.containsAll(blockingRecords),
                        "C7_BLOCKING_RECORD_RESTORED. Zeroing removed the exact seal or the Stand ban");
                test.assertTrue(remainingRecords.size() == blockingRecords.size()
                        && !zeroer.hasEffect(MobEffects.DAMAGE_RESISTANCE)
                        && notices.equals(List.of(Map.of(author.getUUID(), new TwohZeroing.Outcome(0, false, false, 1)))),
                        "C7_ELIGIBLE_RECORD_NOT_RESTORED. Zeroing should restore resistance and credit only its writer");
            } finally {
                ZEROERS.remove(zeroer.getUUID());
                restoreFixture(zeroer);
                power.setStand(null);
            }
        } finally {
            ZeroingAbilities.unregister(standId, "time_stop");
        }
        test.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_zeroing")
    public static void zeroingCannotClearRecordsAcrossOrInsideTheRealm(GameTestHelper test) throws java.io.IOException {
        var realm = TwohRealmGameTests.heavenLevel(test.getLevel());
        var zeroer = new net.minecraft.world.entity.monster.Zombie(net.minecraft.world.entity.EntityType.ZOMBIE, realm);
        var calls = new ArrayList<ZeroingEvent>();
        var hooks = new TwohZeroing.Hooks(event -> {
            calls.add(event);
            return Map.of();
        }, event -> Set.of(), player -> Optional.empty(), user -> false, player -> Map.of(),
                (event, outcomes) -> {});
        ZEROERS.add(zeroer.getUUID());
        try {
            for (var level : List.of(test.getLevel(), realm)) {
                TwohZeroing.onZeroing(new ZeroingEvent(zeroer, level, zeroer.getBoundingBox(), false), hooks);
                test.assertTrue(calls.isEmpty(), "Forbidden zeroing reached the mark clearing route in " + level.dimension());
            }
        } finally {
            ZEROERS.remove(zeroer.getUUID());
            zeroer.discard();
        }
        test.succeed();
    }

    private static void addResistance(GameTestHelper test, ServerPlayer author, LivingEntity target) {
        var definition = Objects.requireNonNull(OverwriteDefinitions.current().operation(
                TheWorldOverHeavenAddon.id("effect_beneficial")));
        test.assertTrue(LivingOverwriteHandlers.apply(author, target, definition, "minecraft:resistance", 1, null, 600)
                && target.hasEffect(MobEffects.DAMAGE_RESISTANCE), "Fixture could not write an active state record");
    }

    private static void restoreFixture(LivingEntity target) {
        for (var record : OverwriteStates.records(target)) {
            OverwriteStates.restore(target, record.id());
        }
    }

    private static final class TestPlayer extends ServerPlayer implements AutoCloseable {
        private final EmbeddedChannel channel;

        TestPlayer(GameTestHelper test) {
            this(test, new GameProfile(UUID.randomUUID(), "zeroing_test"));
        }

        private TestPlayer(GameTestHelper test, GameProfile profile) {
            super(test.getLevel().getServer(), test.getLevel(), profile, ClientInformation.createDefault());
            var transport = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(transport);
            connection = new ServerGamePacketListenerImpl(server, transport, this,
                    CommonListenerCookie.createInitial(profile, false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener listener) {}
            };
            setPos(test.absoluteVec(new Vec3(0.5, 1.0, 0.5)));
        }

        @Override
        public void close() {
            discard();
            channel.finishAndReleaseAll();
        }
    }
}
