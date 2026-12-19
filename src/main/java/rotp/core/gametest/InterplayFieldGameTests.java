package rotp.core.gametest;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.SyncAttachmentsPayload;
import rotp.core.api.interplay.*;
import rotp.core.core.JojoMod;
import rotp.core.init.ModDataAttachmentTypes;

@GameTestHolder(JojoMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class InterplayFieldGameTests {
    @GameTest(template = "empty")
    public static void rainHasLocalBoundsAndLifetime(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(1, 1, 1));
        Vec3 base = Vec3.atBottomCenterOf(p);
        for (int i = 0; i < 50; i++) {
            var owner = EntityType.COW.create(level);
            Interplay.field(owner, base.add(32 * i, 0, 0), 3, Element.WATER, 3, 4);
        }
        h.assertTrue(Interplay.fieldAt(level, p.east(3).above(3), Element.WATER), "rain edge");
        h.assertTrue(!Interplay.fieldAt(level, p.east(4), Element.WATER)
                && !Interplay.fieldAt(level, p.below(), Element.WATER)
                && !Interplay.fieldAt(level, p.above(4), Element.WATER), "outside the cylinder");
        var second = EntityType.COW.create(level);
        Interplay.field(second, base, 2, Element.WATER, 20);
        Interplay.field(second, base.add(-20, 0, 0), 2, Element.WATER, 20);
        h.assertTrue(Interplay.fieldAt(level, p.west(20), Element.WATER), "moved source");
        Interplay.clearField(second, Element.WATER);
        h.assertTrue(!Interplay.fieldAt(level, p.west(20), Element.WATER)
                && Interplay.fieldAt(level, p, Element.WATER), "cleared the wrong source");
        h.runAfterDelay(4, () -> {
            h.assertTrue(!Interplay.fieldAt(level, p, Element.WATER), "expired rain");
            h.succeed();
        });
    }

    // The Sun's radius is a setting without an upper bound: a field is never expanded into one entry per chunk.
    @GameTest(template = "empty", batch = "interplay_wide_field")
    public static void aWideFieldIsNotIndexedChunkByChunk(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        Vec3 base = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 1, 1)));
        Vec3 far = base.add(1500, 1, 0);
        var owner = EntityType.COW.create(level);
        var fields = level.getData(ModDataAttachmentTypes.ELEMENT_FIELDS.get());
        Map<?, ?> chunks = privateMap(fields, "chunks");
        int before = chunks.size();
        Interplay.field(owner, base, 2000, Element.LIGHT, 3, 4);
        h.assertTrue(chunks.size() - before <= 1024, "a wide field was indexed in " + (chunks.size() - before) + " chunks");
        Map<?, ?> wide = privateMap(fields, "wide");
        int wideBefore = wide.size() - 1;
        h.assertTrue(Interplay.fieldAt(level, far, Element.LIGHT) && !Interplay.fieldAt(level, base.add(2100, 1, 0), Element.LIGHT)
                && !Interplay.fieldAt(level, base.add(1500, 5, 0), Element.LIGHT), "the wide field lost its bounds");
        Interplay.field(owner, base, 3, Element.LIGHT, 3, 4);
        h.assertTrue(!Interplay.fieldAt(level, far, Element.LIGHT) && Interplay.fieldAt(level, base.add(0, 1, 0), Element.LIGHT),
                "a field that narrowed kept its wide reach");
        // past the int range of block coordinates
        Interplay.field(owner, base, 1.0E10, Element.LIGHT, 3, 4);
        h.assertTrue(Interplay.fieldAt(level, far, Element.LIGHT) && Interplay.fieldAt(level, base.add(0, 1, 0), Element.LIGHT),
                "a field wider than the block coordinates lost its centre");
        Interplay.field(owner, base, 2000, Element.LIGHT, 3, 4);
        Interplay.clearField(owner, Element.LIGHT);
        h.assertTrue(!Interplay.fieldAt(level, far, Element.LIGHT) && wide.size() == wideBefore, "a cleared wide field stayed");
        Interplay.field(owner, base, 2000, Element.LIGHT, 2, 4);
        h.runAfterDelay(3, () -> {
            h.assertTrue(!Interplay.fieldAt(level, far, Element.LIGHT) && chunks.size() <= before && wide.size() == wideBefore,
                    "an expired wide field stayed");
            h.succeed();
        });
    }

    private static Map<?, ?> privateMap(ElementFields fields, String name) throws ReflectiveOperationException {
        Field field = ElementFields.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<?, ?>) field.get(fields);
    }

    // A portal trip gives the client a new level without rain; the server must not keep the old one's baseline.
    @GameTest(template = "empty", batch = "interplay_moisture_travel")
    public static void rainIsSentAgainAfterAPortalTrip(GameTestHelper h) {
        var level = h.getLevel();
        Vec3 spot = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 1, 1)));
        var driver = new TimeFlowVehicleSyncGameTests.Driver(level);
        driver.player.setPos(spot);
        h.assertTrue(level.addFreshEntity(driver.player), "Fixture: the player did not join the level");
        var owner = EntityType.COW.create(level);
        Interplay.field(owner, spot, 3, Element.WATER, 40, 4);
        // Only this class's listeners: a mock player meets no other mod's dimension or respawn handling.
        IEventBus bus = BusBuilder.builder().build();
        bus.register(ElementFields.class);
        Runnable cleanUp = () -> {
            Interplay.clearField(owner, Element.WATER);
            driver.close();
        };
        h.runAfterDelay(2, () -> {
            int dry = rain(driver, true);
            if (rain(driver, false) != 1) {
                cleanUp.run();
                h.fail("Fixture: the rain was not sent");
            }
            bus.post(new PlayerEvent.PlayerChangedDimensionEvent(driver.player, level.dimension(), Level.NETHER));
            bus.post(new PlayerEvent.PlayerChangedDimensionEvent(driver.player, Level.NETHER, level.dimension()));
            if (rain(driver, true) != dry + 2) {
                cleanUp.run();
                h.fail("a portal trip left the new client level with the old level's rain");
            }
            h.runAfterDelay(2, () -> {
                try {
                    h.assertTrue(rain(driver, false) == 2, "the rain was not sent to the new client level");
                    bus.post(new PlayerEvent.PlayerRespawnEvent(driver.player, false));
                    h.assertTrue(rain(driver, true) == dry + 3, "a respawn kept the rain of the client level it replaced");
                }
                catch (RuntimeException failure) {
                    cleanUp.run();
                    throw failure;
                }
                h.runAfterDelay(2, () -> {
                    try {
                        h.assertTrue(rain(driver, false) == 3, "the rain was not sent again after the respawn");
                    }
                    finally {
                        cleanUp.run();
                    }
                    h.succeed();
                });
            });
        });
    }

    private static int rain(TimeFlowVehicleSyncGameTests.Driver driver, boolean dry) {
        return (int) driver.outbound.stream().filter(packet -> packet instanceof ClientboundCustomPayloadPacket custom
                && custom.payload() instanceof MoisturePayload moisture && moisture.fields().isEmpty() == dry).count();
    }

    // Every block of a wide contact can match one data rule: the same charge in the same tick is not sent again.
    @GameTest(template = "empty", batch = "interplay_charge_repeat")
    public static void aRepeatedChargeIsNotSentAgain(GameTestHelper h) {
        try (var driver = new TimeFlowVehicleSyncGameTests.Driver(h.getLevel())) {
            var player = driver.player;
            long base = synced(driver);
            Interplay.charge(player, Element.ELECTRIC, 2, 40, player.getUUID());
            long first = synced(driver) - base;
            Interplay.charge(player, Element.ELECTRIC, 2, 40, player.getUUID());
            long repeated = synced(driver) - base;
            Interplay.charge(player, Element.ELECTRIC, 3, 40, player.getUUID());
            long changed = synced(driver) - base;
            h.assertTrue(first == 1 && repeated == 1 && changed == 2 && Interplay.strength(player, Element.ELECTRIC) == 3,
                    "charges were sent " + first + ", " + repeated + ", " + changed + " times");
        }
        h.succeed();
    }

    private static long synced(TimeFlowVehicleSyncGameTests.Driver driver) {
        return driver.outbound.stream().filter(packet -> packet instanceof ClientboundCustomPayloadPacket custom
                && custom.payload() instanceof SyncAttachmentsPayload).count();
    }

    // disabledRules takes a rule's full id: Sheer Heart Attack's heat search stays off then, not only its trigger.
    @GameTest(template = "empty", batch = "interplay_heat_gate")
    public static void aRuleDisabledByItsIdRunsNoHeatSearch(GameTestHelper h) throws ReflectiveOperationException {
        Creeper mob = h.spawnWithNoFreeWill(EntityType.CREEPER, new BlockPos(1, 2, 1));
        HeatSeekingGoal goal = new HeatSeekingGoal(mob, () -> false);
        Field scan = HeatSeekingGoal.class.getDeclaredField("nextScan");
        scan.setAccessible(true);
        ModConfigSpec.ConfigValue<List<? extends String>> rules =
                InterplayConfig.SPEC.getValues().get(List.of("interplay", "disabledRules"));
        List<? extends String> original = rules.get();
        try {
            rules.set(List.of(JojoMod.resLoc("sheer_heart_heat").toString()));
            h.assertTrue(!goal.canUse() && scan.getInt(goal) == 0, "a rule disabled by its id still searched for heat");
            rules.set(List.of());
            goal.canUse();
            h.assertTrue(scan.getInt(goal) > 0, "Fixture: the enabled rule did not search");
        }
        finally {
            rules.set(original);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "interplay_charge")
    public static void switchingOffStopsNewTriggersOnly(GameTestHelper h) {
        var entity = EntityType.COW.create(h.getLevel());
        var setting = InterplayConfig.switchFor("rapier_block");
        boolean original = setting.get();
        Interplay.charge(entity, Element.COLD, 2, 3, entity.getUUID());
        try {
            setting.set(false);
            h.assertTrue(!InterplayRules.trigger(JojoMod.resLoc("rapier_block"), Element.FIRE,
                    entity, null, entity.blockPosition(), () -> h.fail("disabled rule")), "rule still active");
            h.assertTrue(Interplay.strength(entity, Element.COLD) == 2
                    && Interplay.elementsOf(entity).contains(Element.COLD), "charge lost");
        }
        finally {
            setting.set(original);
        }
        h.runAfterDelay(4, () -> {
            h.assertTrue(!Interplay.elementsOf(entity).contains(Element.COLD), "charge outlived duration");
            h.succeed();
        });
    }
}
