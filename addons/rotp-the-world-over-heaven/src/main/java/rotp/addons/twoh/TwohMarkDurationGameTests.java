package rotp.addons.twoh;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.TouchMarksPayload;
import rotp.addons.twoh.net.TouchMarksV2Payload;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.addons.twoh.overwrite.OverwriteMarks;
import rotp.addons.twoh.overwrite.revive.ReviveRecords;
import rotp.addons.twoh.overwrite.stand.StandOverwriteMarks;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohMarkDurationGameTests {
    private static final String BATCH = "twohMarkDuration";
    private static final BlockPos POS = new BlockPos(2, 1, 2);

    private TwohMarkDurationGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void zeroPartsExpiresAtThirtySeconds(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.touch(scene.pig);
            scene.tick(599);
            scene.present(scene.pig, true);
            scene.tick(600);
            scene.present(scene.pig, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void eachHeldStageDoublesTheDuration(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            for (int k = 1; k < CorpsePower.PART_COUNT; k++) {
                scene.parts(k);
                long start = scene.now();
                scene.touch(scene.pig);
                long ticks = 600L << k;
                helper.assertValueEqual(scene.expiry(scene.pig), start + ticks, "Deadline for " + k + " parts");
                scene.tick(start - scene.start + ticks);
                scene.present(scene.pig, false);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void gainingPartsExtendsExistingMarksFromContact(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.touch(scene.pig);
            scene.tick(500);
            scene.parts(2);
            helper.assertValueEqual(scene.expiry(scene.pig), scene.start + 2400, "Upgrade must use the last touch");
            scene.tick(2399);
            scene.present(scene.pig, true);
            scene.tick(2400);
            scene.present(scene.pig, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void fullSetPermanentlyUpgradesCurrentMarks(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.touch(scene.pig);
            scene.tick(40);
            scene.parts(CorpsePower.PART_COUNT);
            helper.assertTrue(scene.packets.size() >= 2, "Full-set upgrade did not publish a new deadline");
            helper.assertValueEqual(scene.expiry(scene.pig), Long.MAX_VALUE, "Full-set deadline");
            scene.parts(0);
            scene.tick(900_000);
            scene.present(scene.pig, true);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void configuredStageDurationsApply(GameTestHelper helper) {
        var ordinary = duration(helper, "markDuration0Seconds");
        int before = ordinary.get();
        try (var scene = new Scene(helper)) {
            ordinary.set(1);
            scene.touch(scene.pig);
            scene.tick(19);
            scene.present(scene.pig, true);
            scene.tick(20);
            scene.present(scene.pig, false);
            ordinary.set(-1);
            scene.touch(scene.pig);
            scene.tick(621);
            scene.present(scene.pig, true);
        } finally {
            ordinary.set(before);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void theFullSetHasADurationOfItsOwn(GameTestHelper helper) {
        var full = duration(helper, "markDuration" + CorpsePower.PART_COUNT + "Seconds");
        int before = full.get();
        helper.assertValueEqual(full.getDefault(), TwohConfig.UNLIMITED, "The full set's duration as it comes");
        try (var scene = new Scene(helper)) {
            full.set(1);
            scene.parts(CorpsePower.PART_COUNT);
            scene.touch(scene.pig);
            scene.tick(19);
            scene.present(scene.pig, true);
            scene.tick(20);
            scene.present(scene.pig, false);
        } finally {
            full.set(before);
        }
        helper.succeed();
    }

    @SuppressWarnings("unchecked")
    static ModConfigSpec.ConfigValue<Integer> duration(GameTestHelper helper, String key) {
        Object entry = TwohConfig.SERVER.getValues().get(List.of(key));
        helper.assertTrue(entry instanceof ModConfigSpec.ConfigValue<?>, "No mark duration setting " + key);
        return (ModConfigSpec.ConfigValue<Integer>) entry;
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void fistRefreshesAnOverwriteTouch(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.touch(scene.pig);
            scene.tick(500);
            scene.writer.attack(scene.pig);
            helper.assertValueEqual(OverwriteMarks.marks(scene.writer).getFirst().contactGameTime(),
                    scene.start + 500, "Fist refresh");
            scene.tick(1099);
            scene.present(scene.pig, true);
            scene.tick(1100);
            scene.present(scene.pig, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void losingPartsDoesNotShortenExistingMarks(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.parts(2);
            scene.touch(scene.pig);
            scene.tick(30);
            scene.parts(0);
            var fresh = helper.spawnWithNoFreeWill(EntityType.COW, POS);
            scene.touch(fresh);
            scene.tick(630);
            scene.present(scene.pig, true);
            scene.present(fresh, false);
            scene.touch(scene.pig);
            scene.tick(3029);
            scene.present(scene.pig, true);
            scene.tick(3030);
            scene.present(scene.pig, false);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void expiryPublishesRemovalWithoutRegistration(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.touch(scene.pig);
            var records = ReviveRecords.get(scene.writer.server);
            var owner = scene.writer.getUUID();
            var id = scene.pig.getUUID();
            helper.assertTrue(records.live(owner, id) == null, "A contact registered the target for revival");
            scene.tick(600);
            helper.assertTrue(OverwriteMarks.marks(scene.writer).isEmpty() && records.live(owner, id) == null
                    && !OverwriteMarks.hasPositionHistoryMark(scene.pig)
                    && scene.packets.getLast().removedIds().equals(List.of(scene.pig.getId())),
                    "Expiry kept the mark, registered a revival, or failed to publish removal");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void markWireCarriesDeadlineAndRefresh(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            scene.touch(scene.pig);
            helper.assertValueEqual(scene.expiry(scene.pig), scene.start + 600, "Original wire deadline");
            scene.tick(35);
            scene.touch(scene.pig);
            helper.assertValueEqual(scene.expiry(scene.pig), scene.start + 635, "Refreshed wire deadline");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void markedStandExpiresWithItsUser(GameTestHelper helper) {
        try (var scene = new Scene(helper)) {
            var target = new TwohMockPlayer(helper);
            NetworkRegistry.configureMockConnection(target.connection.getConnection());
            helper.getLevel().addNewPlayer(target);
            var power = PowerClass.STAND.attachGet(target);
            power.setStand(ModStands.THE_WORLD.get());
            helper.assertTrue(power.getPowerType().summon(target, power), "Missing enemy Stand");
            scene.touch(target);
            helper.assertTrue(StandOverwriteMarks.contact(scene.writer, power.getSummonedStandEntity()),
                    "Stand contact failed");
            scene.tick(600);
            helper.assertTrue(StandOverwriteMarks.marks(scene.writer).isEmpty(), "Expired Stand still selectable");
            scene.present(target, false);
        }
        helper.succeed();
    }

    private static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final List<TouchMarksV2Payload> packets = new ArrayList<>();
        final TwohMockPlayer writer;
        final LivingEntity pig;
        final long start;

        Scene(GameTestHelper helper) {
            this.helper = helper;
            writer = new TwohMockPlayer(helper, packet -> {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof TouchMarksV2Payload marks) packets.add(marks);
            });
            NetworkRegistry.configureMockConnection(writer.connection.getConnection());
            helper.getLevel().addNewPlayer(writer);
            PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
            pig = helper.spawnWithNoFreeWill(EntityType.PIG, POS);
            start = now();
            packets.clear();
        }

        long now() { return writer.server.overworld().getGameTime(); }

        void tick(long offset) {
            writer.server.getWorldData().overworldData().setGameTime(start + offset);
            OverwriteMarks.onTick(new ServerTickEvent.Post(() -> true, writer.server));
        }

        @SuppressWarnings("unchecked")
        void parts(int k) {
            var publication = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES
                    .get(ResourceLocation.parse("rotp_d4c:held_saint_corpse"));
            helper.assertTrue(publication != null, "D4C fixture required");
            writer.setData(publication, Set.copyOf(CorpsePower.PART_IDS.subList(0, k)));
            CorpsePower.refresh(writer);
            helper.assertValueEqual(CorpsePower.partIds(writer).size(), k, "Held stage");
            tick(now() - start);
        }

        void touch(LivingEntity target) {
            helper.assertTrue(OverwriteMarks.contact(writer, target), "Touch failed");
        }

        void present(LivingEntity target, boolean expected) {
            helper.assertTrue(OverwriteMarks.hasMark(writer, target) == expected
                            && OverwriteMarks.isVisible(writer, target.getUUID()) == expected,
                    "Expected mark present=" + expected + " at age " + (now() - start));
        }

        long expiry(LivingEntity target) {
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                TouchMarksV2Payload.STREAM_CODEC.encode(buffer, packets.getLast());
                var decoded = TouchMarksV2Payload.STREAM_CODEC.decode(buffer);
                var rows = new ArrayList<TouchMarksPayload>();
                new TwohClientHooks() {
                    @Override public void touchMarks(TouchMarksPayload packet) { rows.add(packet); }
                }.touchMarks(decoded);
                var wire = rows.getFirst();
                helper.assertValueEqual(wire.entityIds()[0], target.getId(), "Marker identity");
                return wire.expiryGameTimes()[0];
            } finally {
                buffer.release();
            }
        }

        @Override public void close() {
            writer.server.getWorldData().overworldData().setGameTime(start);
            OverwriteMarks.clear(writer);
            StandOverwriteMarks.clear(writer);
        }
    }
}
