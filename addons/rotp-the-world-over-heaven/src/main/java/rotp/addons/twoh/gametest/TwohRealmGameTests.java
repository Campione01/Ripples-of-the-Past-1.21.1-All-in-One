package rotp.addons.twoh;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.progress.LoggerChunkProgressListener;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.net.RealmFxPayload;
import rotp.addons.twoh.net.RealmFxPayload.CopyFrame;
import rotp.addons.twoh.net.RealmFxPayload.CopyPhase;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.realm.RealmAbility;
import rotp.addons.twoh.realm.RealmRadius;
import rotp.addons.twoh.realm.RealmRealityCopy;
import rotp.addons.twoh.realm.RealmRecovery;
import rotp.addons.twoh.realm.RealmRecovery.Arena;
import rotp.addons.twoh.realm.RealmRecovery.ReturnPoint;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.addons.twoh.realm.mixin.RealmTicketAccess;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.api.stand.ZeroingEvent;
import rotp.core.core.JojoRegistries;
import rotp.core.init.power.ModStands;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.ability.controls.InputMethod;
import rotp.core.powersystem.ability.input.ActionInputBuffer.BufferingState;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohRealmGameTests {
    private static final int CAST_TICKS = 26;
    private static final int END_TICKS = 42;
    // GameTest observes the previous ServerTickEvent.Post.
    private static final int EARLIEST_COPY_OPEN_SAMPLE = CAST_TICKS + 1;
    private static final int COPY_LOAD_TIMEOUT_TICKS = 420;
    private static final double FIXTURE_COPY_MILLIS = 80.0D;
    private static final TwohRealm.CopySettings COPY_SETTINGS = new TwohRealm.CopySettings(2, 2, 3, 8, FIXTURE_COPY_MILLIS);
    private static final TwohRealm.CopySettings REFERENCE_COPY_SETTINGS = new TwohRealm.CopySettings(45, 4, 8, 2048);

    private TwohRealmGameTests() {}

    @GameTest(template = "empty", batch = "twoh_realm_world")
    public static void o33HeavenDimensionAndFloor(GameTestHelper helper) throws IOException {
        var server = helper.getLevel().getServer();
        var dimension = TwohRealm.DIMENSION.location();
        var stem = readHeavenStem(helper.getLevel());
        helper.assertTrue(stem.type().is(ResourceKey.create(Registries.DIMENSION_TYPE, dimension)),
                "Heaven must use its registered dimension type");
        var blocked = TagKey.create(Registries.DIMENSION_TYPE, ResourceLocation.parse("jojo_ripples:blocks_zeroing"));
        helper.assertTrue(stem.type().is(blocked) && !helper.getLevel().dimensionTypeRegistration().is(blocked),
                "Only the Dark Dimension should block zeroing");
        try (var reader = server.getResourceManager().openAsReader(dimension.withPrefix("dimension_type/").withSuffix(".json"))) {
            var type = DimensionType.DIRECT_CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow();
            helper.assertTrue(type.hasSkyLight(), "Heaven dimension JSON must enable skylight");
            helper.assertValueEqual(type.ambientLight(), 0.18F, "Heaven dimension JSON ambient light");
            helper.assertTrue(!type.hasFixedTime(), "Heaven's server clock supplies the default night");
            helper.assertValueEqual(type.effectsLocation(), TheWorldOverHeavenAddon.id("heaven"), "Heaven dimension JSON effects");
        }
        var floorId = TheWorldOverHeavenAddon.id("over_heaven_floor");
        helper.assertTrue(BuiltInRegistries.BLOCK.containsKey(floorId), "Heaven lost its registered floor block");
        var floor = BuiltInRegistries.BLOCK.get(floorId);
        var state = floor.defaultBlockState();
        helper.assertTrue(state.getRenderShape() == RenderShape.INVISIBLE && !state.canOcclude(),
                "Heaven floor must be invisible and non-occluding");
        helper.assertValueEqual(state.getLightEmission(helper.getLevel(), BlockPos.ZERO), 12, "Heaven floor light emission");
        helper.assertValueEqual(state.getDestroySpeed(helper.getLevel(), BlockPos.ZERO), -1.0F, "Heaven floor hardness");
        helper.assertTrue(floor.asItem() == Items.AIR && BuiltInLootTables.EMPTY.equals(floor.getLootTable()),
                "Heaven floor must have no survival item or drops");
        helper.assertTrue(stem.generator() instanceof FlatLevelSource, "Heaven must use the flat generator");
        var flat = (FlatLevelSource) stem.generator();
        var layers = flat.settings().getLayersInfo();
        helper.assertTrue(layers.size() == 2 && layers.getFirst().getHeight() == 64 && layers.getFirst().getBlockState().isAir()
                        && layers.getLast().getHeight() == 1 && layers.getLast().getBlockState().is(floor) && flat.getMinY() == 0,
                "Heaven floor must occupy y=64 with its top at y=65");
        helper.assertTrue(JojoRegistries.ABILITY_TYPES_REG.containsKey(TheWorldOverHeavenAddon.id("realm")),
                "Realm ability is missing from the ability registry");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_cast_and_return", timeoutTicks = 420)
    public static void o28RealmCastAndO29EarlyReturn(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        RealmRadius.setPreference(caster, 45);
        var leaving = scene.pig(scene.origin.add(4, 0, 0));
        var entering = scene.pig(scene.origin.add(0, 43, 0));
        var outside = scene.pig(scene.origin.add(0, 0, 43));
        var lower = scene.pig(scene.origin.add(-3, -2, 1));
        var guest = scene.player(scene.origin.add(2, 3, -3));
        guest.setYRot(31);
        guest.setXRot(-12);
        var guestPoint = ReturnPoint.of(guest);
        var offset = new Vec3(7, 2, 4);
        var entrantOrigin = scene.origin.add(offset);
        caster.setYRot(63);
        caster.setXRot(-14);
        var casterPoint = ReturnPoint.of(caster);

        helper.assertTrue(!RealmService.toggle(caster), "Realm started without the cast price");
        TwohSoulEnergy.set(caster, 250);
        RealmArrivalFixtures.warmNextCast(caster);
        helper.assertTrue(RealmService.toggle(caster), "Realm fixture could not start the cast");
        helper.assertValueEqual(TwohSoulEnergy.get(caster), 150L, "Realm cast cost at the press");
        helper.runAfterDelay(8, () -> {
            leaving.setPos(scene.origin.add(4, 44, 0));
            entering.setPos(entrantOrigin);
        });

        // The GameTest ticker runs before ServerTickEvent.Post, where Realm advances.
        helper.runAfterDelay(CAST_TICKS, () -> helper.assertTrue(caster.level() == scene.source,
                "Realm pulled before the 26-tick lead-in completed"));
        helper.runAfterDelay(CAST_TICKS + 1, () -> {
            helper.assertTrue(caster.level() == scene.heaven && TwohRealm.isInOwnRealm(caster),
                    "Realm did not form at the 26th tick");
            var stand = PowerClass.STAND.get(caster).getSummonedStandEntity();
            helper.assertTrue(stand != null && stand.level() == scene.heaven,
                    "The summoned Stand did not follow its caster to the realm");
            helper.assertTrue(entering.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION
                            && lower.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION,
                    "Realm pull did not select the living entities present at completion");
            helper.assertTrue(scene.source.getEntity(leaving.getUUID()) == leaving && outside.level() == scene.source
                            && scene.heaven.getEntity(outside.getUUID()) == null,
                    "Realm pulled an entity that left during the cast or stood 43 blocks away");
        });
        helper.startSequence().thenWaitUntil(() -> {
            var pulled = scene.heaven.getEntity(entering.getUUID());
            var grounded = scene.heaven.getEntity(lower.getUUID());
            helper.assertTrue(pulled instanceof Pig && grounded instanceof Pig,
                    "Realm arrivals never became visible in the destination entity sections");
            helper.assertTrue(TwohRealm.isInsideOwnRealm(caster, pulled)
                            && at(pulled, caster.position().add(offset))
                            && at(grounded, caster.position().add(-3, -2, 1)) && grounded.getY() == 65,
                    "Realm pull lost relative offsets or buried the lowest guest");
            caster.setYRot(-48);
            caster.setXRot(20);
            guest.setYRot(-64);
            guest.setXRot(27);
        });

        int closeTick = CAST_TICKS + 15 * 20;
        helper.runAfterDelay(closeTick, () -> helper.assertTrue(RealmService.toggle(caster),
                "Caster could not end the active realm"));
        helper.runAfterDelay(closeTick + END_TICKS, () -> {
            helper.assertTrue(caster.level() == scene.heaven,
                    "Realm returned participants before the 42-tick close cue completed");
            caster.setYRot(-48);
            caster.setXRot(20);
            guest.setYRot(-64);
            guest.setXRot(27);
        });
        helper.runAfterDelay(closeTick + END_TICKS + 1, () -> {
            helper.assertValueEqual(TwohSoulEnergy.get(caster), 216L, "Realm refund of 66 souls after 15 seconds");
            var returned = scene.source.getEntity(entering.getUUID());
            helper.assertTrue(caster.level() == scene.source && at(caster, casterPoint.position())
                            && returned instanceof Pig && at(returned, entrantOrigin),
                    "Realm close did not return the caster and participant to their own origin positions");
            helper.assertTrue(caster.getYRot() == -48 && caster.getXRot() == 20
                            && guest.level() == scene.source && at(guest, guestPoint.position())
                            && guest.getYRot() == -64 && guest.getXRot() == 27,
                    "Realm close changed the caster or participant view at transfer");
            var stand = PowerClass.STAND.get(caster).getSummonedStandEntity();
            helper.assertTrue(stand != null && stand.level() == scene.source, "The summoned Stand did not follow its caster back");
            var recovery = RealmRecovery.get(scene.source.getServer());
            helper.assertTrue(recovery.returnFor(caster).isEmpty() && recovery.returnFor(returned).isEmpty(),
                    "Realm close kept return points after successful transfers");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_realm_conversion_return", timeoutTicks = 420)
    public static void realmCloseRestoresPulledMobFromObject(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        RealmRadius.setPreference(caster, 45);
        var original = scene.pig(scene.origin.add(0, 43, 0));
        var originalId = original.getUUID();
        var origin = scene.origin.add(7, 2, 4);
        var pulled = new ArrayList<Pig>();
        var returned = new ArrayList<Pig>();
        scene.watchHeavenJoins(event -> {
            if (event.getEntity() instanceof Pig pig && originalId.equals(pig.getUUID())) {
                if (event.getLevel() == scene.heaven) pulled.add(pig);
                else if (event.getLevel() == scene.source) returned.add(pig);
                else return;
                scene.directlySpawned.add(pig);
            }
        });
        TwohSoulEnergy.set(caster, 250);
        RealmArrivalFixtures.warmNextCast(caster);
        helper.assertTrue(RealmService.toggle(caster), "The conversion fixture could not cast the realm");
        helper.runAfterDelay(8, () -> original.setPos(origin));
        helper.runAfterDelay(CAST_TICKS + 1, () -> {
            helper.assertTrue(caster.level() == scene.heaven && TwohRealm.isInOwnRealm(caster),
                    "The conversion fixture did not form a realm");
            helper.assertTrue(original.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION
                            && pulled.size() == 1 && pulled.getFirst().isAddedToLevel()
                            && pulled.getFirst().isAlive() && pulled.getFirst().level() == scene.heaven,
                    "The realm did not transfer the pig from its origin");
            var session = TwohRealm.ownSessionId(caster).orElseThrow();
            var subject = pulled.getFirst();
            var recovery = RealmRecovery.get(caster.server);
            helper.assertTrue(recovery.returnFor(subject, session).filter(point -> point.position().equals(origin)).isPresent(),
                    "The realm did not save the pig's own origin");
            var boat = ConversionResult.entity(scene.heaven, EntityType.BOAT).orElseThrow();
            var outcome = ConversionService.convert(caster, subject, boat, 1, session, () -> true);
            var vessel = outcome.representation();
            helper.assertTrue(outcome.success() && vessel != null && vessel.getType() == EntityType.BOAT
                            && vessel.level() == scene.heaven && vessel.isAddedToLevel() && vessel.isAlive(),
                    "The realm-priced conversion did not create an object vessel");
            scene.directlySpawned.add(vessel);
            helper.assertTrue(subject.isRemoved() && ConversionService.record(caster.server, outcome.recordId())
                    .filter(record -> record.active() && session.equals(record.realm())).isPresent(),
                    "The object did not replace the pulled mob with an active realm conversion");

            helper.assertTrue(RealmService.back(caster), "The conversion fixture could not close the realm");
            helper.assertTrue(caster.level() == scene.source && TwohRealm.ownSessionId(caster).isEmpty(),
                    "The realm did not return its caster");
            helper.assertTrue(vessel.isRemoved() && scene.heaven.getEntity(vessel.getUUID()) == null
                            && scene.source.getEntity(vessel.getUUID()) == null
                            && ConversionService.record(caster.server, outcome.recordId()).isEmpty(),
                    "The object or its conversion record survived realm closure");
            helper.assertTrue(returned.size() == 1 && returned.getFirst().isAddedToLevel()
                            && returned.getFirst().isAlive() && returned.getFirst().level() == scene.source
                            && originalId.equals(returned.getFirst().getUUID()) && at(returned.getFirst(), origin),
                    "The original mob did not return to its own position");
            helper.assertTrue(recovery.returnFor(returned.getFirst()).isEmpty(),
                    "The restored mob kept its saved return point after leaving the realm");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_realm_interruption", timeoutTicks = 45)
    public static void o28RecallInterruptsRealmCast(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var target = scene.pig(scene.origin.add(3, 0, 0));
        TwohSoulEnergy.set(caster, 100);
        helper.assertTrue(RealmService.toggle(caster), "Realm fixture could not start the interrupted cast");
        helper.runAfterDelay(4, () -> {
            var power = PowerClass.STAND.get(caster);
            power.getPowerType().forceUnsummon(caster, power);
        });
        helper.runAfterDelay(CAST_TICKS + 1, () -> {
            helper.assertTrue(caster.level() == scene.source && scene.source.getEntity(target.getUUID()) == target,
                    "A cast interrupted by Stand recall still pulled participants");
            helper.assertValueEqual(TwohSoulEnergy.get(caster), 100L, "Realm interruption full refund");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_realm_never_opened", timeoutTicks = 100)
    public static void aCastThatNeverOpensLeavesNoArenaBehind(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var other = scene.caster(scene.origin.add(6, 0, 0));
        TwohSoulEnergy.set(caster, 100);
        TwohSoulEnergy.set(other, 100);
        helper.assertTrue(RealmService.toggle(caster), "The first cast did not start");
        // Only the second arena is loaded beforehand. Nobody could recover the first one within a tick.
        RealmArrivalFixtures.warmNextCast(other);
        helper.assertTrue(RealmService.toggle(other), "The second cast did not start");
        var unused = scene.savedArena(caster).orElseThrow();
        var entered = scene.savedArena(other).orElseThrow();
        helper.assertTrue(scene.isHeld(unused) && scene.isHeld(entered), "A cast does not load its arena");
        var stray = EntityType.PIG.create(scene.heaven);
        stray.setPos(entered.centre());
        scene.mobs.add(stray.getUUID());
        helper.assertTrue(scene.heaven.addFreshEntity(stray), "Nothing got into the second arena");
        for (var owner : scene.casters) {
            var power = PowerClass.STAND.get(owner);
            power.getPowerType().forceUnsummon(owner, power);
        }
        helper.startSequence()
                .thenExecuteAfter(1, () -> helper.assertTrue(scene.savedArena(caster).isEmpty() && !scene.isHeld(unused),
                        "An arena that nobody has ever been in is still kept and loaded"))
                .thenWaitUntil(() -> RealmArrivalFixtures.awaitPaced(scene.heaven, () -> helper.assertTrue(
                        scene.savedArena(other).isEmpty() && !scene.isHeld(entered)
                                && scene.source.getEntity(stray.getUUID()) instanceof Pig,
                        "Whoever had got into the arena of a cast that never opened did not come home")))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_zeroing", timeoutTicks = 65)
    public static void realmZeroingOnlyEscapesDuringFormation(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var preview = scene.player(scene.origin.add(3, 0, 0));
        var newlyPulled = scene.player(scene.origin.add(-3, 0, 0));
        var late = scene.player(scene.origin.add(0, 0, 3));
        var last = scene.player(scene.origin.add(0, 0, -3));
        var home = newlyPulled.position();
        TwohSoulEnergy.set(caster, 100);
        RealmArrivalFixtures.warmNextCast(caster);
        helper.assertTrue(RealmService.toggle(caster), "Realm fixture could not start the cast for the zeroing window");
        helper.runAfterDelay(5, () -> {
            TwohMockPlayer.holdParts(caster, 2);
            TwohMockPlayer.holdParts(preview, 1);
            helper.assertTrue(TwohRealm.escapeFormingRealm(preview).isEmpty(), "The pull of somebody with more of the Corpse was escaped");
            // Two with the same number: he can still free himself, and only himself.
            TwohMockPlayer.holdParts(caster, 1);
            helper.assertTrue(TwohRealm.escapeFormingRealm(preview).filter(caster.getUUID()::equals).isPresent(),
                    "C7_REALM_PREVIEW_CASTER");
            TwohMockPlayer.holdParts(caster, 0);
            helper.assertTrue(TwohRealm.escapeFormingRealm(preview).isEmpty(), "C7_REALM_PREVIEW_ALREADY_EXCLUDED");
        });
        helper.runAfterDelay(CAST_TICKS - 1, () -> helper.assertTrue(
                TwohRealm.escapeFormingRealm(last).isPresent(), "The last wind-up tick must allow escape"));
        helper.runAfterDelay(CAST_TICKS, () -> helper.assertTrue(newlyPulled.level() == scene.source
                        && TwohRealm.escapeFormingRealm(newlyPulled).isEmpty(),
                "The pull must be final at tick 26, even before the transfer runs"));
        for (int tick : List.of(1, 2, 20, 21)) {
            helper.runAfterDelay(CAST_TICKS + tick, () -> {
                var session = TwohRealm.ownSessionId(caster).orElseThrow();
                helper.assertTrue(TwohRealm.escapeFormingRealm(newlyPulled).isEmpty()
                                && !RealmService.escapeOnSuccessfulZeroing(late)
                                && preview.level() == scene.source && last.level() == scene.source
                                && newlyPulled.level() == scene.heaven && late.level() == scene.heaven
                                && RealmService.isInSession(newlyPulled, session)
                                && RealmRecovery.get(caster.server).returnFor(newlyPulled, session).isPresent(),
                        "A formed realm lost its guest or return point at tick " + tick);
            });
        }
        helper.runAfterDelay(CAST_TICKS + 22, () -> {
            helper.assertTrue(RealmService.back(caster) && caster.level() == scene.source && late.level() == scene.source
                            && newlyPulled.level() == scene.source && at(newlyPulled, home),
                    "Normal realm closure must return every guest to the original position");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_zeroing_copy", timeoutTicks = 100)
    public static void copyPreparationAndSlowCopyDoNotExtendZeroing(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var guest = scene.player(scene.origin.add(3, 0, 0));
        var last = scene.player(scene.origin.add(-3, 0, 0));
        scene.pressRealityCopy(new TwohRealm.CopySettings(4, 2, 3, 1, FIXTURE_COPY_MILLIS));
        helper.assertTrue(TwohRealm.escapeFormingRealm(guest).isEmpty(), "An unpublished copy allowed escape");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
                scene.copyProgress("Copy did not start").processed() > 0, "Waiting for the first copy tick"))
                .thenExecute(() -> helper.assertTrue(TwohRealm.escapeFormingRealm(last).isPresent(),
                        "Copy wind-up did not let its preview guest escape"))
                .thenIdle(CAST_TICKS)
                .thenExecute(() -> {
                    var frame = scene.copyProgress("Copy must still be active");
                    helper.assertTrue(frame.processed() < frame.total() && caster.level() == scene.source
                                    && TwohRealm.escapeFormingRealm(guest).isEmpty(),
                            "A slow copy extended the wind-up");
                    var power = PowerClass.STAND.get(caster);
                    power.getPowerType().forceUnsummon(caster, power);
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_zeroing_native", timeoutTicks = 70)
    public static void onlyManualZeroingEscapesTheCast(GameTestHelper helper) throws Exception {
        if (TwohSealedHitAnswerGameTests.withoutGer(helper)) return;
        var scene = new Scene(helper);
        var caster = scene.caster();
        var user = TwohSealedHitAnswerGameTests.requiem(helper);
        var player = user.player();
        player.setNoGravity(true);
        player.setPos(scene.origin.add(3, 0, 0));
        TwohSoulEnergy.set(caster, 100);
        RealmArrivalFixtures.warmNextCast(caster);
        helper.assertTrue(RealmService.toggle(caster), "Could not begin the realm");
        ZeroingEvent.post(player, scene.source, player.getBoundingBox(), true);
        helper.assertTrue(TwohRealm.onReturnToZero(player), "An automatic answer spent the user's escape");
        helper.assertTrue(!TwohRealm.onReturnToZero(player), "The same escape was accepted twice");
        helper.runAfterDelay(CAST_TICKS + 1, () -> {
            helper.assertTrue(player.level() == scene.source && caster.level() == scene.heaven,
                    "A successful zeroing must leave only its user outside");
            RealmService.back(caster);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_realm_environment")
    public static void realmEnvironmentUsesLiveSessionScope(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var neighbor = scene.player(scene.origin.add(3, 0, 0));
        var clear = rotp.addons.twoh.realm.RealmEnvironment.Weather.CLEAR;
        var rain = rotp.addons.twoh.realm.RealmEnvironment.Weather.RAIN;
        var thunder = rotp.addons.twoh.realm.RealmEnvironment.Weather.THUNDER;
        try {
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 45) && RealmArrivalFixtures.sendPrepared(List.of(neighbor), 45),
                    "Realm environment fixture could not open two arenas");
            var id = TwohRealm.ownSessionId(caster).orElseThrow();
            var neighborId = TwohRealm.ownSessionId(neighbor).orElseThrow();
            var environment = TwohRealm.environment(caster).orElseThrow();
            var neighborEnvironment = TwohRealm.environment(neighbor).orElseThrow();
            var floor = caster.blockPosition().below();
            helper.assertTrue(TwohRealm.containsRulePosition(scene.heaven, floor, id)
                            && !TwohRealm.containsRulePosition(scene.heaven, neighbor.blockPosition(), id)
                            && !TwohRealm.containsRulePosition(scene.source, floor, id)
                            && TwohRealm.containsRulePosition(scene.heaven, neighbor.blockPosition(), neighborId),
                    "Realm position rule leaked into a different arena or dimension");
            long now = scene.heaven.getGameTime();
            long day = scene.heaven.getDayTime();
            boolean raining = scene.heaven.isRaining();
            environment.setWeather(rain, now);
            environment.setTime(rotp.addons.twoh.realm.RealmEnvironment.TimeOfDay.NOON, now, day);
            environment.holdWeather(11L, thunder);
            environment.holdTime(12L, 18000L);
            var held = environment.snapshot(now + 30, day, clear);
            var unrelated = neighborEnvironment.snapshot(now + 30, day, clear);
            helper.assertTrue(held.weather() == thunder && held.dayTime() == 18000L && held.timeHeld()
                            && unrelated.weather() == clear && unrelated.dayTime() == day
                            && scene.heaven.getDayTime() == day && scene.heaven.isRaining() == raining,
                    "Realm environment rule leaked into another arena or rewrote the shared dimension");
            environment.removeHold(11L);
            environment.removeHold(12L);
            var unheld = environment.snapshot(now + 30, day, clear);
            helper.assertTrue(unheld.weather() == rain && unheld.timeOverridden() && !unheld.timeHeld()
                            && unheld.dayTime() % 24000L == 6030L,
                    "Removing Realm environment holds did not restore its underlying weather and advancing time");
            RealmService.back(caster);
            helper.assertTrue(TwohRealm.environment(caster.server, id).isEmpty()
                            && !TwohRealm.containsRulePosition(scene.heaven, floor, id)
                            && TwohRealm.environment(neighbor).orElseThrow() == neighborEnvironment,
                    "Ending Realm did not clear its environment and keep the other arena active");
            helper.succeed();
        } finally {
            RealmService.back(neighbor);
            RealmService.back(caster);
        }
    }

    @GameTest(template = "empty", batch = "twoh_realm_stand_loss", timeoutTicks = 140)
    public static void realmAbilityClosesWhenCasterLosesTwoh(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var guest = scene.player(scene.origin.add(2, 0, 0));
        TwohSoulEnergy.set(caster, 500);
        RealmArrivalFixtures.warmNextCast(caster);
        helper.assertTrue(RealmService.toggle(caster), "The player could not open their Heaven realm");
        helper.startSequence()
                .thenIdle(CAST_TICKS + 1)
                .thenExecute(() -> {
                    helper.assertTrue(TwohRealm.isInOwnRealm(caster) && guest.level() == scene.heaven,
                            "The realm did not pull the caster and guest");
                    useStandDisc(helper, caster, new StandInstance(ModStands.STAR_PLATINUM.get()));
                    helper.assertTrue(!TheWorldOverHeavenAddon.isTwoh(caster), "The disc did not replace TWOH");
                })
                .thenWaitUntil(() -> helper.assertTrue(caster.level() == scene.source && guest.level() == scene.source
                                && TwohRealm.ownSessionId(caster).isEmpty(),
                        "G6_D14_REALM_LEFT_OPEN: the cast realm did not end on Stand loss"))
                .thenExecute(() -> helper.assertValueEqual(TwohSoulEnergy.get(caster), 400L,
                        "Losing TWOH must preserve the balance after the opening cost"))
                .thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_stand_loss_paid", timeoutTicks = 150)
    public static void realmStopsChargingAfterTwohStandReplacement(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        TwohSoulEnergy.set(caster, 5_206);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 1), "The operator could not open the realm");
        helper.runAfterDelay(21, () -> {
            helper.assertValueEqual(TwohSoulEnergy.get(caster), 5_205L, "First realm overtime charge");
            useStandDisc(helper, caster, new StandInstance(ModStands.STAR_PLATINUM.get()));
            helper.assertTrue(!TheWorldOverHeavenAddon.isTwoh(caster), "The disc did not replace TWOH");
        });
        helper.runAfterDelay(42, () -> helper.assertValueEqual(TwohSoulEnergy.get(caster), 5_205L,
                "G6_D14_OVERTIME_AFTER_STAND_LOSS: realm charged a player who lost TWOH"));
        helper.startSequence()
                .thenIdle(42)
                .thenWaitUntil(() -> helper.assertTrue(caster.level() == scene.source,
                        "The operator-opened TWOH realm did not return its caster"))
                .thenExecute(() -> {
                    helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 4) && caster.level() == scene.heaven,
                            "An operator should still be able to send a player without TWOH to Heaven");
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    helper.assertTrue(caster.level() == scene.heaven && RealmService.back(caster),
                            "An operator-created visit without TWOH should last until its normal end");
                    useStandDisc(helper, caster, new StandInstance(TheWorldOverHeavenAddon.TWOH.get()));
                    helper.assertTrue(TheWorldOverHeavenAddon.isTwoh(caster), "The disc did not restore TWOH");
                    helper.assertValueEqual(TwohSoulEnergy.get(caster), 5_205L,
                            "Reacquiring TWOH must preserve the existing balance");
                })
                .thenSucceed();
    }

    private static void useStandDisc(GameTestHelper helper, ServerPlayer player, StandInstance stand) {
        var stack = StandDiscItem.withStand(stand);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var result = stack.getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(result.getResult().consumesAction(), "The fixture Stand disc did not apply");
    }

    @GameTest(template = "empty", batch = "twoh_realm_overtime_live", timeoutTicks = 125)
    public static void realmChargesEachOvertimeSecondAndReturnsAfterCue(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        TwohSoulEnergy.set(caster, 2);
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster), 1), "Realm overtime fixture could not open the arena");
        helper.runAfterDelay(20, () ->
                helper.assertValueEqual(TwohSoulEnergy.get(caster), 2L, "Realm charged before the free time ran out"));
        helper.runAfterDelay(21, () ->
                helper.assertValueEqual(TwohSoulEnergy.get(caster), 1L, "Realm did not charge the first overtime second"));
        helper.runAfterDelay(41, () ->
                helper.assertValueEqual(TwohSoulEnergy.get(caster), 0L, "Realm did not charge the second overtime second"));
        helper.runAfterDelay(61, () -> helper.assertTrue(TwohRealm.isInOwnRealm(caster),
                "An exhausted realm returned its caster before the close cue"));
        helper.runAfterDelay(61 + END_TICKS, () -> {
            helper.assertTrue(caster.level() == scene.source && !TwohRealm.isInOwnRealm(caster),
                    "An exhausted realm did not return its caster after the close cue");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_realm_rules_and_loot")
    public static void realmKeepsItsFloorAndReturnsProtectedLoot(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var guest = scene.player(scene.origin.add(3, 0, 0));
        helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(caster, guest), 45), "Realm rules fixture could not open the arena");
        var id = TwohRealm.ownSessionId(caster).orElseThrow();
        var level = scene.heaven;
        var floor = caster.blockPosition().below();
        var floorState = level.getBlockState(floor);
        var checked = new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(level, floor, floorState, guest);
        var ownerControl = new net.neoforged.neoforge.event.level.BlockEvent.BreakEvent(level, floor, floorState, caster);
        NeoForge.EVENT_BUS.post(checked);
        NeoForge.EVENT_BUS.post(ownerControl);
        helper.assertTrue(checked.isCanceled() && !ownerControl.isCanceled(),
                "Realm block rules did not distinguish the participant from the caster");

        var ordinary = new net.minecraft.world.entity.item.ItemEntity(level, caster.getX(), caster.getY() + 1,
                caster.getZ(), new ItemStack(Items.STICK));
        var bound = new net.minecraft.world.entity.item.ItemEntity(level, caster.getX(), caster.getY() + 1,
                caster.getZ(), new ItemStack(Items.BONE));
        helper.assertTrue(level.addFreshEntity(ordinary) && level.addFreshEntity(bound),
                "Realm loot fixture could not add its control entities");
        scene.mobs.add(ordinary.getUUID());
        scene.mobs.add(bound.getUUID());
        TwohSoulEnergy.markRealmBound(bound, id);
        var d4cSpine = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_spine");
        net.minecraft.world.entity.item.ItemEntity relic = null;
        if (BuiltInRegistries.ITEM.containsKey(d4cSpine)) {
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(d4cSpine));
            var standProof = net.minecraft.tags.TagKey.create(Registries.ITEM,
                    ResourceLocation.fromNamespaceAndPath("jojo_ripples", "stand_proof"));
            helper.assertTrue(stack.is(standProof), "Loaded D4C did not publish its stand_proof tag");
            relic = new net.minecraft.world.entity.item.ItemEntity(level, caster.getX(), caster.getY() + 1,
                    caster.getZ(), stack);
            helper.assertTrue(level.addFreshEntity(relic), "Realm loot fixture could not add its protected corpse");
            scene.mobs.add(relic.getUUID());
            TwohSoulEnergy.markRealmBound(relic, id);
        }
        helper.assertTrue(RealmService.back(caster), "Realm rules fixture could not close the arena");
        helper.assertTrue(scene.source.getEntity(ordinary.getUUID()) instanceof net.minecraft.world.entity.item.ItemEntity
                        && scene.source.getEntity(bound.getUUID()) == null && bound.isRemoved(),
                "Realm close failed to return ordinary loot or discard its created item");
        if (relic != null) {
            var returned = scene.source.getEntity(relic.getUUID());
            helper.assertTrue(returned instanceof net.minecraft.world.entity.item.ItemEntity item
                            && item.getItem().getItem() == BuiltInRegistries.ITEM.get(d4cSpine),
                    "Realm cleanup destroyed the stand_proof corpse");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_overtime_price")
    public static void o29RealmOvertimePrice(GameTestHelper helper) {
        long realm = 0;
        long timeStop = 0;
        for (int second = 0; second < 120; second++) {
            realm += RealmService.overtimeCost(second, 1, 5);
            timeStop += TwohTimeStop.overtimeCost(2, 5, second);
            int elapsed = second + 1;
            long expected = switch (elapsed) {
                case 10 -> 15;
                case 20 -> 50;
                case 30 -> 105;
                case 45 -> 225;
                case 60 -> 390;
                default -> -1;
            };
            if (expected >= 0) {
                helper.assertValueEqual(realm, expected, "Realm overtime total at " + elapsed + " seconds");
            }
            helper.assertTrue(realm < timeStop, "Realm overtime must stay below Time Stop at " + elapsed + " seconds");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_wire")
    public static void realmRiftAndSessionCodec(GameTestHelper helper) {
        var copyId = UUID.randomUUID();
        var source = new BlockPos(-15, 72, 91);
        var destination = new BlockPos(1024, 65, -3072);
        List<RealmFxPayload> packets = List.of(
                RealmFxPayload.rift(new Vec3(-11.25, 75, 18.5), 43.5F, 9127, 92_010),
                RealmFxPayload.riftEnd(9127),
                RealmFxPayload.session(1024.5, -3071.5, 45.5F, 65, 912, 92_010, 45,
                        new int[]{21, 4, 17}, RealmFxPayload.HOME_FIELD | RealmFxPayload.AURA_ARMOR | RealmFxPayload.SOUL_PRICE),
                RealmFxPayload.realityCopy(912, new CopyFrame(copyId, Level.OVERWORLD.location(), source, destination,
                        32, 4, 24, 0, 80_000, CopyPhase.START, -5_003_725_008L, -1, -4)),
                RealmFxPayload.realityCopy(912, new CopyFrame(copyId, Level.OVERWORLD.location(), source, destination,
                        32, 4, 24, 39_991, 80_000, CopyPhase.PROGRESS, -5_003_725_008L, 24, 8)));
        for (var packet : packets) {
            assertRealmWireRoundTrip(helper, packet);
        }
        helper.succeed();
    }

    private static void assertRealmWireRoundTrip(GameTestHelper helper, RealmFxPayload packet) {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            RealmFxPayload.STREAM_CODEC.encode(buf, packet);
            helper.assertValueEqual(RealmFxPayload.STREAM_CODEC.decode(buf), packet, packet.phase() + " payload round trip");
            helper.assertTrue(!buf.isReadable(), packet.phase() + " decoder left unread fields");
        } finally {
            buf.release();
        }
    }

    @GameTest(template = "empty", batch = "twoh_realm_recovery")
    public static void realmArenaAndNonPlayerReturnSurviveSave(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var data = RealmRecovery.load(new CompoundTag(), registries);
        var mob = EntityType.PIG.create(level);
        var arena = new Arena(UUID.randomUUID(), UUID.randomUUID(), new Vec3(1024.5, 65, 2048.5), 45.0,
                new ReturnPoint(Level.NETHER, new Vec3(-9, 70, 18), 30, 10));
        var returnPoint = new ReturnPoint(Level.END, new Vec3(21, 65, -7), 75, -16);
        long first = data.allocateArenaSlot();
        long second = data.allocateArenaSlot();
        helper.assertValueEqual(second, first + 1, "Consecutive Realm arena slots");
        data.saveArena(arena);
        data.setReturn(mob, arena.id(), returnPoint);
        var attachmentOnly = RealmRecovery.load(new CompoundTag(), registries);
        var savedMob = EntityType.PIG.create(level);
        savedMob.load(mob.saveWithoutId(new CompoundTag()));
        helper.assertValueEqual(attachmentOnly.returnFor(savedMob, arena.id()), Optional.of(returnPoint),
                "Realm return attachment after entity NBT reload");
        var player = new TwohMockPlayer(helper);
        var respawned = new TwohMockPlayer(helper);
        data.setReturn(player, arena.id(), arena.casterReturn());
        respawned.restoreFrom(player, false);
        helper.assertValueEqual(attachmentOnly.returnFor(respawned, arena.id()), Optional.of(arena.casterReturn()),
                "Player Realm return attachment after death clone");

        var restored = RealmRecovery.load(data.save(new CompoundTag(), registries), registries);
        var reloadedMob = EntityType.PIG.create(level);
        reloadedMob.setUUID(mob.getUUID());
        helper.assertValueEqual(restored.arenas(), List.of(arena), "Saved Realm arena and caster return point");
        helper.assertValueEqual(restored.allocateArenaSlot(), second + 1, "Next Realm arena slot after reload");
        var otherSession = UUID.randomUUID();
        restored.clearReturn(reloadedMob, otherSession);
        helper.assertTrue(restored.returnFor(reloadedMob, otherSession).isEmpty(), "Realm return matched another session UUID");
        restored.removeArena(arena.id());
        helper.assertValueEqual(restored.returnFor(reloadedMob, arena.id()), Optional.of(returnPoint),
                "Saved non-player Realm return point after arena removal");
        helper.assertTrue(restored.arenas().isEmpty(), "Recovered Realm arena was retained");
        restored.clearReturn(reloadedMob, arena.id());
        helper.assertTrue(RealmRecovery.load(restored.save(new CompoundTag(), registries), registries)
                        .returnFor(reloadedMob).isEmpty(), "Cleared Realm return came back after reload");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a55_variation", timeoutTicks = 100)
    public static void a55CopyRequiresVariation(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var normal = scene.caster();
        var marker = new BlockPos(1, 1, 0);
        scene.setCopySource(marker, Blocks.DIAMOND_BLOCK.defaultBlockState());
        scene.pressRealm(false);
        helper.assertTrue(TwohRealm.realityCopyProgress(normal).isEmpty(), "A55_NORMAL_PRESS_STARTED_COPY");
        helper.startSequence().thenWaitUntil(() ->
                helper.assertTrue(normal.level() == scene.heaven && TwohRealm.isInOwnRealm(normal),
                        "The normal Realm press did not open Heaven")).thenExecute(() -> {
            helper.assertTrue(TwohRealm.realityCopyProgress(normal).isEmpty()
                            && scene.heaven.getBlockState(normal.blockPosition().offset(marker)).isAir(),
                    "A55_NORMAL_REALM_COPIED_SOURCE");
            helper.assertTrue(RealmService.back(normal), "The normal Realm could not close");
            normal.discard();

            var copyCaster = scene.caster();
            var start = scene.pressRealityCopy();
            helper.startSequence().thenWaitUntil(() -> scene.assertCopyComplete(copyCaster, start)).thenExecute(() ->
                    helper.assertTrue(scene.heaven.getBlockState(start.arenaCenter().offset(marker)).is(Blocks.DIAMOND_BLOCK),
                            "A55_VARIATION_PRESS_DID_NOT_COPY_SOURCE")).thenSucceed();
        });
    }

    @GameTest(template = "empty", batch = "twoh_a55_containers")
    public static void a55CopyContainersStayEmpty(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var offset = new BlockPos(1, 1, 0);
        var sourcePos = scene.setCopySource(offset, Blocks.CHEST.defaultBlockState());
        var original = chest(helper, scene.source, sourcePos);
        original.setItem(0, new ItemStack(Items.DIAMOND, 7));
        var start = scene.pressRealityCopy();
        helper.startSequence().thenWaitUntil(() -> scene.assertCopyComplete(caster, start)).thenExecute(() -> {
            var level = scene.heaven;
            var pos = start.arenaCenter().offset(offset);
            var copy = chest(helper, level, pos);
            helper.assertTrue(copy.isEmpty() && original.getItem(0).is(Items.DIAMOND)
                            && original.getItem(0).getCount() == 7,
                    "A55_CHEST_CONTENTS_COPIED_OR_SOURCE_MUTATED");

            caster.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 3));
            shiftClickHeldItem(caster, level, pos);
            helper.assertTrue(copy.isEmpty() && caster.getMainHandItem().is(Items.EMERALD)
                            && caster.getMainHandItem().getCount() == 3, "A55_CHEST_PLAYER_INSERT");
            pushFromHopper(helper, level, pos, false);
            helper.assertTrue(copy.isEmpty(), "A55_CHEST_HOPPER_INSERT");

            var controlPos = start.arenaCenter().offset(4, 1, 0);
            level.setBlockAndUpdate(controlPos, Blocks.CHEST.defaultBlockState());
            var control = chest(helper, level, controlPos);
            try {
                shiftClickHeldItem(caster, level, controlPos);
                helper.assertTrue(control.countItem(Items.EMERALD) == 3 && caster.getMainHandItem().isEmpty(),
                        "The same player could not insert stacks into an ordinary chest");
                pushFromHopper(helper, level, controlPos, true);
                helper.assertTrue(control.countItem(Items.IRON_INGOT) == 1,
                        "The same hopper setup did not insert into an ordinary chest");
            } finally {
                control.clearContent();
                level.removeBlock(controlPos, false);
            }
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a55_drops", timeoutTicks = COPY_LOAD_TIMEOUT_TICKS)
    public static void a55CopyBlocksUseNativeLoot(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        caster.setGameMode(GameType.SURVIVAL);
        var offset = new BlockPos(1, 1, 0);
        var chestOffset = new BlockPos(-1, 1, 0);
        var disabledOffset = new BlockPos(0, 1, 1);
        scene.setCopySource(offset, Blocks.OAK_PLANKS.defaultBlockState());
        scene.setCopySource(disabledOffset, Blocks.OAK_PLANKS.defaultBlockState());
        var sourceChest = scene.setCopySource(chestOffset, Blocks.CHEST.defaultBlockState());
        chest(helper, scene.source, sourceChest).setItem(0, new ItemStack(Items.DIAMOND, 7));
        var start = scene.pressRealityCopy();
        var level = scene.heaven;
        var pos = start.arenaCenter().offset(offset);
        var chestPos = start.arenaCenter().offset(chestOffset);
        var disabled = start.arenaCenter().offset(disabledOffset);
        var control = start.arenaCenter().offset(4, 1, 0);
        var area = new AABB(start.arenaCenter()).inflate(5);
        var nativeDrops = new ArrayList<ItemEntity>();
        // Joins can precede visibility in the entity index. Track UUIDs too, since close evacuates ordinary loot.
        scene.watchHeavenJoins(event -> {
            if (event.getLevel() == level && event.getEntity() instanceof ItemEntity item && area.contains(item.position())) {
                nativeDrops.add(item);
                scene.directlySpawned.add(item);
                scene.mobs.add(item.getUUID());
            }
        });
        helper.startSequence().thenWaitUntil(() -> scene.assertCopyComplete(caster, start)).thenExecute(() -> {
            helper.assertTrue(nativeDrops.isEmpty(), "A55_COPY_PLACEMENT_DROPPED_ITEMS");
            helper.assertTrue(level.getBlockState(pos).is(Blocks.OAK_PLANKS) && RealmRealityCopy.isCopied(level, pos)
                            && level.getBlockState(disabled).is(Blocks.OAK_PLANKS) && RealmRealityCopy.isCopied(level, disabled)
                            && RealmRealityCopy.isCopied(level, chestPos) && chest(helper, level, chestPos).isEmpty(),
                    "The copied planks or empty chest were missing");
            var ordinary = Blocks.OAK_PLANKS.defaultBlockState();
            helper.assertTrue(level.setBlockAndUpdate(control, ordinary) && !RealmRealityCopy.isCopied(level, control)
                            && caster.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                            && ordinary.canHarvestBlock(level, control, caster),
                    "The ordinary plank control was not harvestable in survival");
            var blockDrops = level.getGameRules().getRule(GameRules.RULE_DOBLOCKDROPS);
            boolean previousDrops = blockDrops.get();
            try {
                blockDrops.set(true, level.getServer());
                breakForOneDrop(scene, pos, Items.OAK_PLANKS, nativeDrops, "A55_COPY_PLANK_NATIVE_LOOT");
                breakForOneDrop(scene, control, Items.OAK_PLANKS, nativeDrops, "A55_CONTROL_PLANK_NATIVE_LOOT");
                breakForOneDrop(scene, chestPos, Items.CHEST, nativeDrops, "A55_COPY_CHEST_ONLY");
                var diamonds = chest(helper, scene.source, sourceChest).getItem(0);
                helper.assertTrue(diamonds.is(Items.DIAMOND) && diamonds.getCount() == 7, "A55_COPY_BREAK_CHANGED_SOURCE_CHEST");

                blockDrops.set(false, level.getServer());
                helper.assertTrue(caster.gameMode.destroyBlock(disabled) && level.getBlockState(disabled).isAir(),
                        "A55_COPY_DISABLED_DROPS_DID_NOT_BREAK");
                helper.assertTrue(nativeDrops.isEmpty(), "A55_COPY_IGNORED_BLOCK_DROPS_RULE");
            } finally {
                blockDrops.set(previousDrops, level.getServer());
            }
        }).thenSucceed();
    }

    private static void breakForOneDrop(Scene scene, BlockPos pos, Item expected, List<ItemEntity> drops, String failure) {
        scene.helper.assertTrue(scene.caster.gameMode.destroyBlock(pos) && scene.heaven.getBlockState(pos).isAir(),
                failure + " block did not break");
        scene.helper.assertValueEqual(drops.size(), 1, failure + " joined stacks");
        var drop = drops.getFirst();
        scene.helper.assertTrue(drop.blockPosition().equals(pos) && drop.level() == scene.heaven && drop.isAddedToLevel()
                        && drop.isAlive() && drop.getItem().getCount() == 1
                        && ItemStack.isSameItemSameComponents(drop.getItem(), new ItemStack(expected)),
                failure + " expected one unmodified item at " + pos);
        drops.clear();
    }

    @GameTest(template = "empty", batch = "twoh_a55_exclusions", timeoutTicks = COPY_LOAD_TIMEOUT_TICKS)
    public static void a55CopyExcludesUnsafeBlocksAndEntities(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var excluded = Map.ofEntries(
                Map.entry(new BlockPos(1, 1, 0), Blocks.SPAWNER),
                Map.entry(new BlockPos(-1, 1, 0), Blocks.TRIAL_SPAWNER),
                Map.entry(new BlockPos(0, 2, -1), Blocks.NETHER_PORTAL),
                Map.entry(new BlockPos(0, 2, 1), Blocks.END_PORTAL),
                Map.entry(new BlockPos(0, 3, 1), Blocks.END_GATEWAY),
                Map.entry(new BlockPos(0, 1, 1), Blocks.END_PORTAL_FRAME),
                Map.entry(new BlockPos(1, 0, 1), Blocks.COMMAND_BLOCK),
                Map.entry(new BlockPos(1, 1, 1), Blocks.CHAIN_COMMAND_BLOCK),
                Map.entry(new BlockPos(1, 2, 1), Blocks.REPEATING_COMMAND_BLOCK),
                Map.entry(new BlockPos(0, 1, -1), Blocks.STRUCTURE_BLOCK),
                Map.entry(new BlockPos(-1, 1, -1), Blocks.STRUCTURE_VOID));
        excluded.forEach((pos, block) -> scene.setCopySource(pos, block.defaultBlockState()));
        var marker = new BlockPos(-1, 1, 1);
        scene.setCopySource(marker, Blocks.GOLD_BLOCK.defaultBlockState());
        var golemHead = new BlockPos(2, 3, 0);
        // Place the pumpkin before its snow so the source contains an inert preexisting pattern.
        scene.setCopySource(golemHead, Blocks.CARVED_PUMPKIN.defaultBlockState());
        scene.setCopySource(golemHead.below(), Blocks.SNOW_BLOCK.defaultBlockState());
        scene.setCopySource(golemHead.below(2), Blocks.SNOW_BLOCK.defaultBlockState());
        helper.assertTrue(scene.source.getEntitiesOfClass(SnowGolem.class,
                new AABB(BlockPos.containing(scene.origin)).inflate(4)).isEmpty(),
                "The source fixture already had a snow golem");
        var pig = scene.pig(scene.origin.add(0, 0, 2));
        var otherPig = scene.pig(scene.origin.add(0, 0, -2));
        var item = new ItemEntity(scene.source, scene.origin.x - 2, scene.origin.y, scene.origin.z,
                new ItemStack(Items.AMETHYST_SHARD));
        item.setNoGravity(true);
        item.setNeverPickUp();
        item.setDeltaMovement(Vec3.ZERO);
        helper.assertTrue(scene.source.addFreshEntity(item), "The Reality Copy fixture could not add the source item");
        scene.mobs.add(item.getUUID());
        var start = scene.pressRealityCopy();
        var area = new AABB(start.arenaCenter()).inflate(4);
        var arrivals = new ArrayList<Entity>();
        var departures = new LinkedHashMap<UUID, Pig>();
        scene.watchHeavenTravel(event -> {
            if (event.getEntity() instanceof Pig departing && departing.level() == scene.source
                    && event.getDimension().equals(scene.heaven.dimension())) {
                departures.put(departing.getUUID(), departing);
            }
        });
        scene.watchHeavenJoins(event -> {
            if (event.getLevel() == scene.heaven && area.intersects(event.getEntity().getBoundingBox())) {
                arrivals.add(event.getEntity());
            }
        });
        helper.startSequence().thenWaitUntil(() -> scene.assertCopyComplete(caster, start)).thenExecute(() -> {
            helper.assertTrue(scene.heaven.getBlockState(start.arenaCenter().offset(marker)).is(Blocks.GOLD_BLOCK),
                    "Reality Copy did not copy the ordinary block next to its exclusions");
            var sourceHead = start.sourceCenter().offset(golemHead);
            helper.assertTrue(scene.source.getBlockState(sourceHead).is(Blocks.CARVED_PUMPKIN)
                            && scene.source.getBlockState(sourceHead.below()).is(Blocks.SNOW_BLOCK)
                            && scene.source.getBlockState(sourceHead.below(2)).is(Blocks.SNOW_BLOCK),
                    "The inert source snow golem pattern did not survive the fixture");
            var copiedHead = start.arenaCenter().offset(golemHead);
            helper.assertTrue(scene.heaven.getBlockState(copiedHead).is(Blocks.CARVED_PUMPKIN)
                            && scene.heaven.getBlockState(copiedHead.below()).is(Blocks.SNOW_BLOCK)
                            && scene.heaven.getBlockState(copiedHead.below(2)).is(Blocks.SNOW_BLOCK),
                    "A55_COPY_NATIVE_SNOW_GOLEM_CONSUMED_BLOCKS");
            excluded.forEach((pos, block) -> {
                helper.assertTrue(scene.source.getBlockState(start.sourceCenter().offset(pos)).is(block),
                        "The forbidden source state did not survive the fixture: " + block);
                var destination = start.arenaCenter().offset(pos);
                helper.assertTrue(scene.heaven.getBlockState(destination).isAir()
                                && scene.heaven.getChunkAt(destination).getBlockEntity(destination) == null,
                        "A55_COPY_EXCLUDED_BLOCK " + block);
            });
        }).thenExecute(() -> {
            // Join events precede insertion. The added flag reports acceptance even before visible UUID lookup does.
            var pigs = arrivals.stream().filter(Pig.class::isInstance).filter(Entity::isAddedToLevel).distinct().toList();
            for (var original : List.of(pig, otherPig)) {
                helper.assertTrue(original.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION
                                && pigs.stream().anyMatch(arrived -> arrived.getUUID().equals(original.getUUID())
                                        && arrived.isAlive() && arrived.level() == scene.heaven
                                        && area.intersects(arrived.getBoundingBox())),
                        "The ordinary Realm pull did not transfer a source pig: " + original.getUUID());
            }
            // Other nearby pigs can also be pulled. Each arrival must belong to a real source transfer.
            var recovery = RealmRecovery.get(scene.source.getServer());
            helper.assertTrue(pigs.stream().map(Entity::getUUID).distinct().count() == pigs.size(),
                    "A55_COPY_CLONED_SOURCE_MOB: duplicate destination UUID");
            for (var arrived : pigs) {
                var original = departures.get(arrived.getUUID());
                helper.assertTrue(original != null && original.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION
                                && recovery.returnFor(arrived, start.sessionId())
                                        .filter(point -> point.dimension().equals(scene.source.dimension())).isPresent(),
                        "A55_COPY_CLONED_SOURCE_MOB: arrival without a source transfer " + arrived.getUUID());
            }
            helper.assertTrue(scene.source.getEntity(item.getUUID()) == item
                            && arrivals.stream().noneMatch(entity -> entity instanceof ItemEntity dropped
                                    && dropped.getItem().is(Items.AMETHYST_SHARD)),
                    "A55_COPY_CLONED_OR_MOVED_SOURCE_ITEM");
            helper.assertTrue(arrivals.stream().noneMatch(SnowGolem.class::isInstance),
                    "A55_COPY_NATIVE_SNOW_GOLEM_SPAWN");
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_realm_immediate_return", timeoutTicks = 120)
    public static void realmClosesImmediatelyAfterPullAndReturnsEntities(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        RealmRadius.setPreference(caster, 45);
        var pig = scene.pig(scene.origin.add(0, 0, 2));
        var pigOrigin = pig.position();
        var item = new ItemEntity(scene.heaven, 0, 0, 0, new ItemStack(Items.AMETHYST_SHARD, 3));
        item.setNoGravity(true);
        item.setNeverPickUp();
        scene.directlySpawned.add(item);
        scene.mobs.add(item.getUUID());

        var pulled = new ArrayList<Pig>();
        var returnedPigs = new ArrayList<Pig>();
        var returnedItems = new ArrayList<ItemEntity>();
        scene.watchHeavenJoins(event -> {
            if (event.getEntity() instanceof Pig copy && copy.getUUID().equals(pig.getUUID())) {
                if (event.getLevel() == scene.heaven) pulled.add(copy);
                if (event.getLevel() == scene.source) returnedPigs.add(copy);
            }
            if (event.getLevel() == scene.source && event.getEntity() instanceof ItemEntity copy
                    && copy.getUUID().equals(item.getUUID())) {
                returnedItems.add(copy);
            }
        });
        TwohSoulEnergy.set(caster, 250);
        RealmArrivalFixtures.warmNextCast(caster);
        helper.assertTrue(RealmService.toggle(caster), "REALM_IMMEDIATE_CLOSE_CAST_DID_NOT_START");

        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TwohRealm.isInOwnRealm(caster)
                        && pig.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION
                        && pulled.size() == 1 && pulled.getFirst().isAddedToLevel(),
                "REALM_IMMEDIATE_CLOSE_PIG_WAS_NOT_ADMITTED")).thenExecute(() -> {
            var session = TwohRealm.ownSessionId(caster).orElseThrow();
            item.setPos(caster.position().add(2, 1, 0));
            helper.assertTrue(scene.heaven.addFreshEntity(item) && item.isAddedToLevel(),
                    "REALM_IMMEDIATE_CLOSE_CONTROL_ITEM_NOT_ADDED");
            helper.assertTrue(RealmService.back(caster), "REALM_IMMEDIATE_CLOSE_FAILED");
            helper.assertTrue(caster.level() == scene.source && TwohRealm.ownSessionId(caster).isEmpty(),
                    "REALM_IMMEDIATE_CLOSE_CASTER_STRANDED");
            helper.assertTrue(pulled.getFirst().getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION
                            && returnedPigs.size() == 1 && returnedPigs.getFirst().isAddedToLevel()
                            && at(returnedPigs.getFirst(), pigOrigin),
                    "REALM_IMMEDIATE_CLOSE_PIG_RETURNED_ONCE");
            helper.assertTrue(item.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION
                            && returnedItems.size() == 1 && returnedItems.getFirst().isAddedToLevel()
                            && returnedItems.getFirst().getItem().is(Items.AMETHYST_SHARD)
                            && returnedItems.getFirst().getItem().getCount() == 3,
                    "REALM_IMMEDIATE_CLOSE_ITEM_RETURNED_ONCE");
            helper.assertTrue(RealmRecovery.get(scene.source.getServer()).returnFor(returnedPigs.getFirst(), session).isEmpty(),
                    "REALM_IMMEDIATE_CLOSE_RETURN_RECORD_REMAINS");
        }).thenExecuteAfter(2, () -> helper.assertTrue(returnedPigs.size() == 1 && returnedItems.size() == 1,
                "REALM_IMMEDIATE_CLOSE_LATER_EVACUATION_DUPLICATED_ENTITY")).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a55_bed")
    public static void a55CopyBedsDoNotSetRespawn(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var priorRespawn = caster.blockPosition().offset(0, -3, 4);
        caster.setRespawnPosition(scene.source.dimension(), priorRespawn, 27.0F, true, false);
        var headOffset = new BlockPos(1, 0, 0);
        var footOffset = new BlockPos(2, 0, 0);
        var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.WEST);
        var head = bed.setValue(BedBlock.PART, BedPart.HEAD);
        var foot = bed.setValue(BedBlock.PART, BedPart.FOOT);
        scene.setCopySource(headOffset, head);
        scene.setCopySource(footOffset, foot);
        var start = scene.pressRealityCopy();
        helper.startSequence().thenWaitUntil(() -> scene.assertCopyComplete(caster, start)).thenExecute(() -> {
            var level = scene.heaven;
            var headPos = start.arenaCenter().offset(headOffset);
            var footPos = start.arenaCenter().offset(footOffset);
            helper.assertTrue(level.getBlockState(headPos).equals(head) && level.getBlockState(footPos).equals(foot),
                    "Reality Copy did not preserve both bed halves and their facing");
            useBlock(caster, level, footPos);
            useBlock(caster, level, headPos);
            helper.assertTrue(level.getBlockState(headPos).equals(head) && level.getBlockState(footPos).equals(foot),
                    "A55_COPY_BED_NATIVE_USE");
            helper.assertTrue(priorRespawn.equals(caster.getRespawnPosition())
                            && scene.source.dimension().equals(caster.getRespawnDimension())
                            && caster.getRespawnAngle() == 27.0F && caster.isRespawnForced(),
                    "A55_COPY_BED_REPLACED_RESPAWN");
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a55_close", timeoutTicks = 160)
    public static void a55CopyClearsOnRealmClose(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var markers = List.of(new BlockPos(-2, -2, 0), new BlockPos(0, -1, 0),
                new BlockPos(2, 0, 0), new BlockPos(0, 3, -2));
        for (var pos : markers) scene.setCopySource(pos, Blocks.BRICKS.defaultBlockState());
        var container = new BlockPos(0, 1, 1);
        scene.setCopySource(container, Blocks.CHEST.defaultBlockState());
        var outside = new BlockPos(2, -1, 2);
        scene.setCopySource(outside, Blocks.GOLD_BLOCK.defaultBlockState());
        scene.setCopySource(BlockPos.ZERO, Blocks.AIR.defaultBlockState());
        var start = scene.pressRealityCopy();
        var floor = BuiltInRegistries.BLOCK.get(TheWorldOverHeavenAddon.id("over_heaven_floor"));
        helper.startSequence().thenWaitUntil(() -> scene.assertCopyComplete(caster, start)).thenExecute(() -> {
            for (var pos : markers) {
                helper.assertTrue(scene.heaven.getBlockState(start.arenaCenter().offset(pos)).is(Blocks.BRICKS),
                        "The copied close fixture was missing its marker at " + pos);
            }
            chest(helper, scene.heaven, start.arenaCenter().offset(container));
            assertCopyLight(helper, scene.heaven, start.arenaCenter());
            helper.assertTrue(scene.heaven.getBlockState(start.arenaCenter().offset(outside)).is(floor),
                    "A55_COPY_OUTSIDE_CYLINDER");
            helper.assertTrue(RealmService.toggle(caster), "The caster could not start the Realm close cue");
            helper.runAfterDelay(END_TICKS, () -> helper.assertTrue(caster.level() == scene.heaven,
                    "Reality Copy returned its caster before the Realm close cue ended"));
        }).thenWaitUntil(() -> helper.assertTrue(caster.level() == scene.source && !TwohRealm.isInOwnRealm(caster),
                "The copied Realm did not return its caster"))
                .thenWaitUntil(() -> {
                    for (var pos : copyOffsets(COPY_SETTINGS)) {
                        var destination = start.arenaCenter().offset(pos);
                        var state = scene.heaven.getBlockState(destination);
                        helper.assertTrue(pos.getY() == -1 ? state.is(floor) : state.isAir(),
                                "A55_COPY_CLOSE_BLOCKS at " + pos + ": " + state);
                        helper.assertTrue(scene.heaven.getChunkAt(destination).getBlockEntity(destination) == null,
                                "A55_COPY_CLOSE_BLOCK_ENTITY at " + pos);
                    }
                    helper.assertTrue(TwohRealm.realityCopyProgress(caster).isEmpty(), "A55_COPY_CLOSE_ACTIVE_PROGRESS");
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a55_budget", timeoutTicks = COPY_LOAD_TIMEOUT_TICKS)
    public static void a55CopyRespectsTickBudget(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var offsets = copyOffsets(COPY_SETTINGS);
        var markers = copyMarkerOffsets();
        for (var pos : markers) scene.setCopySource(pos, Blocks.GOLD_BLOCK.defaultBlockState());
        scene.setCopySource(BlockPos.ZERO, Blocks.AIR.defaultBlockState());
        var start = scene.pressRealityCopy();
        var volume = assertCopyVolume(helper, start);
        helper.assertValueEqual(volume.geometryCells(), offsets.size(), "Reality Copy cylinder cell count");
        var samples = new Object() {
            int processed;
            int placed;
            int openSample;
            boolean lit;
            boolean sawGroundBeforeTransfer;
            boolean sawBuildingBeforeTransfer;
            boolean sawReadyBeforeTransfer;
        };
        var door = new RealmArrivalFixtures.Pacer(scene.heaven);
        for (int tick = 1; tick < COPY_LOAD_TIMEOUT_TICKS; tick++) {
            int sample = tick;
            helper.runAfterDelay(sample, () -> {
                var frame = scene.copyProgress("A55_COPY_PROGRESS_DISAPPEARED");
                int delta = frame.processed() - samples.processed;
                int[] placedByLayer = new int[start.depth() + start.height() + 1];
                int count = 0;
                for (var pos : markers) {
                    if (scene.heaven.getBlockState(start.arenaCenter().offset(pos)).is(Blocks.GOLD_BLOCK)) {
                        placedByLayer[pos.getY() + start.depth()]++;
                        count++;
                    }
                }
                boolean lit = scene.heaven.getBlockState(start.arenaCenter()).is(Blocks.LIGHT);
                helper.assertTrue(delta >= 0 && delta <= COPY_SETTINGS.blocksPerTick(),
                        "A55_COPY_TICK_BUDGET processed " + delta + " cells in one tick");
                int newPlacements = count - samples.placed + (lit && !samples.lit ? 1 : 0);
                helper.assertTrue(count >= samples.placed && (!samples.lit || lit) && newPlacements <= delta,
                        "A55_COPY_TICK_BUDGET placed " + newPlacements + " blocks for " + delta + " cells");
                samples.processed = frame.processed();
                samples.placed = count;
                samples.lit = lit;

                for (int y = frame.layer() + 1; y <= start.height(); y++) {
                    helper.assertValueEqual(placedByLayer[y + start.depth()], 0, "A55_COPY_LAYER_OUT_OF_ORDER y=" + y);
                }
                assertCopyLightingOrder(scene, frame, volume, List.of(BlockPos.ZERO));
                samples.openSample = assertCopyAdmission(scene, caster, start, frame, volume, sample, samples.openSample);
                if (samples.openSample == 0) {
                    samples.sawGroundBeforeTransfer |= count > 0 && frame.processed() <= volume.groundCells();
                    samples.sawBuildingBeforeTransfer |= placedByLayer[start.depth() + 1] > 0;
                    samples.sawReadyBeforeTransfer |= frame.phase() == CopyPhase.COMPLETE && count == markers.size() && lit;
                    // the door waits for the arrival chunks, which this server's unpaced ticks give no real time to load
                    if (sample >= EARLIEST_COPY_OPEN_SAMPLE) door.waitATick();
                } else {
                    helper.assertTrue(samples.sawGroundBeforeTransfer && samples.sawBuildingBeforeTransfer
                                    && samples.sawReadyBeforeTransfer,
                            "A63_COPY_DID_NOT_PREPARE_GROUND_BUILDING_AND_LIGHT_BEFORE_TRANSFER");
                    helper.assertValueEqual(count, markers.size(), "A63_COPY_TRANSFERRED_WITH_MISSING_MARKERS");
                    assertCopyLight(helper, scene.heaven, start.arenaCenter());
                    if (sample >= samples.openSample + 2) helper.succeed();
                }
            });
        }
    }

    @GameTest(template = "empty", batch = "twoh_a55_default_volume", timeoutTicks = COPY_LOAD_TIMEOUT_TICKS)
    public static void a55DefaultCopyFinishesWithinCast(GameTestHelper helper) throws IOException {
        verifySingleCopy(helper, TwohRealm.CopySettings.DEFAULT);
    }

    @GameTest(template = "empty", batch = "twoh_a55_reference_volume", timeoutTicks = COPY_LOAD_TIMEOUT_TICKS)
    public static void a55ReferenceVolumeCompletes(GameTestHelper helper) throws IOException {
        verifySingleCopy(helper, REFERENCE_COPY_SETTINGS);
    }

    private static void verifySingleCopy(GameTestHelper helper, TwohRealm.CopySettings settings) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        boolean referenceVolume = settings.equals(REFERENCE_COPY_SETTINGS);
        List<BlockPos> terrain = referenceVolume ? copyTerrainMarkers(settings) : List.of();
        for (var pos : terrain) {
            scene.setCopySource(pos, (pos.getY() <= 0 ? Blocks.STONE : Blocks.OAK_PLANKS).defaultBlockState());
        }
        var ground = new BlockPos(3, 0, 1);
        var lights = List.of(BlockPos.ZERO, new BlockPos(-6, 6, 6), new BlockPos(6, 12, -6), new BlockPos(0, 24, 0))
                .stream().filter(pos -> pos.getY() <= settings.height()).toList();
        var dark = List.of(new BlockPos(1, 0, 0), new BlockPos(0, 5, -6), new BlockPos(5, 6, -6), new BlockPos(-6, 6, 5));
        var covered = new BlockPos(6, 6, 0);
        scene.setCopySource(ground, Blocks.COPPER_BLOCK.defaultBlockState());
        scene.setCopySource(covered, Blocks.BRICKS.defaultBlockState());
        lights.forEach(pos -> scene.setCopySource(pos, Blocks.AIR.defaultBlockState()));
        dark.forEach(pos -> scene.setCopySource(pos, Blocks.AIR.defaultBlockState()));
        long beforeWarmup = System.nanoTime();
        var start = scene.pressRealityCopy(settings);
        long afterWarmup = System.nanoTime();
        assertRealmWireRoundTrip(helper, RealmFxPayload.realityCopy(caster.getId(), start));
        if (referenceVolume) {
            helper.assertTrue(start.radius() == 45 && start.depth() == 4 && start.height() == 8
                            && settings.blocksPerTick() == 2048 && settings.millisPerTick() == 3.0D,
                    "A55_REFERENCE_COPY_SETTINGS");
        } else {
            helper.assertTrue(start.radius() == 38
                            && start.depth() == 4 && start.height() == 24 && settings.blocksPerTick() == 2048
                            && settings.millisPerTick() == 3.0D && settings.equals(new TwohRealm.CopySettings(128, 4, 24, 2048)),
                    "A55_DEFAULT_COPY_SETTINGS");
        }
        var volume = assertCopyVolume(helper, start);
        if (referenceVolume && start.edgeSeed() == 0L) {
            helper.assertValueEqual(volume.geometryCells(), 82_693, "A55_REFERENCE_COPY_CYLINDER_CELLS");
        }
        var shape = new RealmRealityCopy.Shape(start.radius(), start.depth(), start.height(), start.edgeSeed());
        var cylinder = new RealmRealityCopy.Shape(start.radius(), start.depth(), start.height(), 0L);
        var floorOffsets = copyFloorOffsets(start.radius());
        var includedEdge = floorOffsets.stream().filter(pos -> shape.contains(BlockPos.ZERO, pos))
                .max(Comparator.comparingInt(TwohRealmGameTests::horizontalDistanceSquared)).orElseThrow();
        var excludedEdge = floorOffsets.stream().filter(pos -> cylinder.contains(BlockPos.ZERO, pos)
                && !shape.contains(BlockPos.ZERO, pos)).findFirst();
        helper.assertTrue(excludedEdge.isPresent() == (start.edgeSeed() != 0), "A55_DEFAULT_COPY_SEEDED_EDGE");
        var outsideRadius = new BlockPos(start.radius() + 1, -1, 0);
        scene.setCopySource(includedEdge, Blocks.IRON_BLOCK.defaultBlockState());
        excludedEdge.ifPresent(pos -> scene.setCopySource(pos, Blocks.GOLD_BLOCK.defaultBlockState()));
        scene.setCopySource(outsideRadius, Blocks.GOLD_BLOCK.defaultBlockState());
        var layerMarkers = new ArrayList<BlockPos>();
        for (int y = 1; y <= start.height(); y++) {
            var marker = new BlockPos(2, y, -2);
            scene.setCopySource(marker, Blocks.COPPER_BLOCK.defaultBlockState());
            layerMarkers.add(marker);
        }
        var samples = new Object() {
            int processed;
            int largestStep;
            int firstWorkSample;
        };
        for (int tick = 1; tick < COPY_LOAD_TIMEOUT_TICKS; tick++) {
            int sample = tick;
            helper.runAfterDelay(sample, () -> {
                var frame = scene.copyProgress("A55_DEFAULT_COPY_PROGRESS_DISAPPEARED at sample " + sample);
                int delta = frame.processed() - samples.processed;
                helper.assertTrue(delta >= 0 && delta <= settings.blocksPerTick(),
                        "A55_DEFAULT_COPY_TICK_BUDGET processed " + delta + " cells in one tick");
                samples.processed = frame.processed();
                samples.largestStep = Math.max(samples.largestStep, delta);

                int openSample = assertCopyAdmission(scene, caster, start, frame, volume, sample, 0);
                if (openSample == 0 && delta > 0 && samples.firstWorkSample == 0) samples.firstWorkSample = sample;
                for (var marker : layerMarkers) {
                    if (marker.getY() > frame.layer()) {
                        helper.assertTrue(scene.heaven.getBlockState(start.arenaCenter().offset(marker)).isAir(),
                                "A55_DEFAULT_COPY_LAYER_OUT_OF_ORDER y=" + marker.getY());
                    }
                }
                assertCopyLightingOrder(scene, frame, volume, lights);
                if (openSample != 0) {
                    var center = start.arenaCenter();
                    var floor = TwohRealm.arenaFloor().getBlock();
                    helper.assertTrue(scene.heaven.getBlockState(center.offset(ground)).is(Blocks.COPPER_BLOCK),
                            "A55_DEFAULT_COPY_GROUND_SURFACE_MISSING");
                    helper.assertTrue(scene.heaven.getBlockState(center.offset(includedEdge)).is(Blocks.IRON_BLOCK)
                                    && excludedEdge.stream().allMatch(pos -> scene.heaven.getBlockState(center.offset(pos)).is(floor))
                                    && scene.heaven.getBlockState(center.offset(outsideRadius)).is(floor),
                            "A55_DEFAULT_COPY_SEEDED_EDGE");
                    assertRealmWireRoundTrip(helper, RealmFxPayload.realityCopy(caster.getId(), frame));
                    for (var marker : layerMarkers) {
                        helper.assertTrue(scene.heaven.getBlockState(start.arenaCenter().offset(marker)).is(Blocks.COPPER_BLOCK),
                                "A55_DEFAULT_COPY_COMPLETED_WITH_MISSING_LAYER y=" + marker.getY());
                    }
                    for (var pos : terrain) {
                        var block = pos.getY() <= 0 ? Blocks.STONE : Blocks.OAK_PLANKS;
                        helper.assertTrue(scene.heaven.getBlockState(start.arenaCenter().offset(pos)).is(block),
                                "A55_REFERENCE_COPY_COMPLETED_WITH_MISSING_TERRAIN at " + pos);
                    }
                    for (var light : lights) assertCopyLight(helper, scene.heaven, start.arenaCenter().offset(light));
                    helper.assertTrue(dark.stream().allMatch(pos -> scene.heaven.getBlockState(start.arenaCenter().offset(pos)).isAir()),
                            "A55_COPY_LIGHT_OFF_LATTICE");
                    helper.assertTrue(scene.heaven.getBlockState(start.arenaCenter().offset(covered)).is(Blocks.BRICKS),
                            "A55_COPY_LIGHT_REPLACED_SOLID");
                    helper.assertTrue(lights.stream().allMatch(pos -> scene.source.getBlockState(start.sourceCenter().offset(pos)).isAir()),
                            "A55_COPY_LIGHT_MUTATED_SOURCE");
                    helper.assertTrue(caster.isAlive() && scene.heaven.noBlockCollision(caster, caster.getBoundingBox()),
                            "A55_DEFAULT_COPY_CASTER_OBSTRUCTED");
                    LogUtils.getLogger().info("A63 {} Reality Copy prepared {} geometry cells and {} lighting candidates before "
                                    + "transfer at sample {}, peaked at {} work units per tick, first worked at sample {}, "
                                    + "fixture chunk warmup {} ms",
                            referenceVolume ? "reference" : "default", volume.geometryCells(), frame.total() - volume.geometryCells(),
                            openSample, samples.largestStep, samples.firstWorkSample, (afterWarmup - beforeWarmup) / 1_000_000);
                    helper.succeed();
                }
            });
        }
    }

    @GameTest(template = "empty", batch = "twoh_a55_boundary")
    public static void a55CopyBoundaryUsesSessionSeed(GameTestHelper helper) {
        int radius = 32;
        long firstSeed = -5_003_725_008L;
        var center = new BlockPos(1023, 65, -2082);
        var shape = new RealmRealityCopy.Shape(radius, 4, 24, firstSeed);
        var repeated = new RealmRealityCopy.Shape(radius, 4, 24, firstSeed);
        var next = new RealmRealityCopy.Shape(radius, 4, 24, 3_077_855_219L);
        var legacy = new RealmRealityCopy.Shape(radius, 4, 24, 0L);
        int roughCells = 0;
        int varyingCells = 0;
        for (var offset : copyFloorOffsets(radius + 1)) {
            boolean withinRadius = horizontalDistanceSquared(offset) <= radius * radius;
            boolean first = shape.contains(BlockPos.ZERO, offset);
            boolean second = next.contains(BlockPos.ZERO, offset);
            helper.assertTrue((!first && !second) || withinRadius, "A55_COPY_EDGE_EXCEEDS_MAXIMUM_RADIUS " + offset);
            helper.assertValueEqual(legacy.contains(BlockPos.ZERO, offset), withinRadius, "A55_COPY_LEGACY_SMOOTH_EDGE");
            helper.assertValueEqual(repeated.contains(center, center.offset(offset)), first, "A55_COPY_EDGE_SEED_DETERMINISM");
            if (withinRadius && !first) roughCells++;
            if (first != second) varyingCells++;
        }
        helper.assertTrue(roughCells > 0 && varyingCells > 0, "A55_COPY_EDGE_SEED_DID_NOT_VARY");
        helper.assertTrue(shape.contains(center, center.below(4)) && shape.contains(center, center.above(24))
                        && !shape.contains(center, center.below(5)) && !shape.contains(center, center.above(25)),
                "A55_COPY_SEEDED_VERTICAL_BOUNDS");

        var registries = helper.getLevel().registryAccess();
        var data = RealmRecovery.load(new CompoundTag(), registries);
        var owner = UUID.randomUUID();
        var point = new ReturnPoint(Level.OVERWORLD, Vec3.ZERO, 0.0F, 0.0F);
        var seededArena = new Arena(UUID.randomUUID(), owner, center.getCenter(), 45.0, point, Optional.of(shape));
        var legacyArena = new Arena(UUID.randomUUID(), owner, center.east(1024).getCenter(), 45.0, point, Optional.of(legacy));
        data.saveArena(seededArena);
        data.saveArena(legacyArena);
        var tag = data.save(new CompoundTag(), registries);
        helper.assertTrue(!tag.getList("arenas", Tag.TAG_COMPOUND).getCompound(1).getCompound("reality_copy").contains("edge_seed"),
                "The legacy arena fixture must omit its seed");
        helper.assertValueEqual(RealmRecovery.load(tag, registries).arenas(), List.of(seededArena, legacyArena),
                "A55_COPY_EDGE_SEED_RECOVERY");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "twoh_a55_collision")
    public static void a55CopyLiftsOccupantsOrSkipsBlockedCells(GameTestHelper helper) throws IOException {
        var scene = new Scene(helper);
        var caster = scene.caster();
        var sourcePig = scene.pig(scene.origin.add(0, 0, 2));
        var blocked = scene.player(scene.origin.add(80, 0, 0));
        var residentPig = EntityType.PIG.create(scene.heaven);
        helper.assertTrue(residentPig != null, "The copied-terrain fixture could not create its resident pig");
        var movableOffset = new BlockPos(-4, 1, 0);
        var blockedOffset = new BlockPos(4, 1, 0);
        var overheadOffset = new BlockPos(0, 2, 0);
        for (var pos : List.of(movableOffset, blockedOffset, overheadOffset)) {
            scene.setCopySource(pos, Blocks.BRICKS.defaultBlockState());
        }
        var start = scene.pressRealityCopy(new TwohRealm.CopySettings(4, 2, 3, 25, FIXTURE_COPY_MILLIS));
        var center = start.arenaCenter();
        var movableCell = center.offset(movableOffset);
        var blockedCell = center.offset(blockedOffset);
        var roof = blockedCell.above(2);
        var casterOverhead = center.offset(overheadOffset);
        var pigArrival = center.south(2);
        for (var pos : List.of(roof, center, pigArrival)) {
            scene.heaven.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        scene.positionCopyPlayer(blocked, Vec3.atBottomCenterOf(blockedCell));
        residentPig.removeFreeWill();
        residentPig.setNoGravity(true);
        residentPig.setPos(Vec3.atBottomCenterOf(movableCell));
        helper.assertTrue(scene.heaven.addFreshEntity(residentPig), "A55_COPY_PIG_FIXTURE_NOT_SPAWNED");
        scene.directlySpawned.add(residentPig);
        scene.mobs.add(residentPig.getUUID());
        for (var occupant : List.of(residentPig, blocked)) {
            var pos = occupant == blocked ? blockedCell : movableCell;
            var bounds = occupant.getBoundingBox();
            helper.assertTrue(occupant.level() == scene.heaven && occupant.isAlive()
                            && at(occupant, Vec3.atBottomCenterOf(pos)) && bounds.intersects(new AABB(pos))
                            && scene.heaven.getBlockState(pos).isAir() && scene.heaven.noCollision(occupant, bounds),
                    "A55_COPY_OCCUPANT_FIXTURE_DID_NOT_INTERSECT " + occupant.getType() + " at " + pos);
            var swept = bounds.minmax(bounds.move(0, 1, 0));
            helper.assertValueEqual(scene.heaven.noBlockCollision(occupant, swept), occupant != blocked,
                    "A55_COPY_OCCUPANT_FIXTURE_UPWARD_PATH " + occupant.getType() + " at " + pos);
        }

        var guests = new ArrayList<Pig>();
        scene.watchHeavenJoins(event -> {
            if (event.getLevel() == scene.heaven && event.getEntity() instanceof Pig guest
                    && guest.getUUID().equals(sourcePig.getUUID())) guests.add(guest);
        });
        helper.startSequence().thenWaitUntil(() -> scene.assertCopyAdmitted(caster, start)).thenExecute(() -> {
            scene.assertCopyComplete(caster, start);
            helper.assertTrue(scene.heaven.getBlockState(center).is(Blocks.BEDROCK)
                            && scene.heaven.getBlockState(casterOverhead).is(Blocks.BRICKS)
                            && caster.isAlive() && caster.getY() >= casterOverhead.getY() + 1
                            && scene.heaven.noBlockCollision(caster, caster.getBoundingBox()),
                    "A63_COPY_CASTER_ENTERED_OBSTRUCTED_TERRAIN at " + caster.position());
            helper.assertTrue(sourcePig.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION && guests.size() == 1,
                    "A63_COPY_GUEST_WAS_NOT_ADMITTED_ONCE");
            var guest = guests.getFirst();
            helper.assertTrue(scene.heaven.getBlockState(pigArrival).is(Blocks.BEDROCK) && guest.level() == scene.heaven
                            && guest.isAddedToLevel() && guest.isAlive() && guest.getY() >= pigArrival.getY() + 1
                            && scene.heaven.noBlockCollision(guest, guest.getBoundingBox()),
                    "A63_COPY_GUEST_ENTERED_OBSTRUCTED_TERRAIN at " + guest.position());

            var feet = Vec3.atBottomCenterOf(movableCell);
            helper.assertTrue(residentPig.level() == scene.heaven && residentPig.isAlive()
                            && scene.heaven.getBlockState(movableCell).is(Blocks.BRICKS)
                            && residentPig.getY() >= movableCell.getY() + 1
                            && Math.abs(residentPig.getX() - feet.x) < 1.0E-6 && Math.abs(residentPig.getZ() - feet.z) < 1.0E-6
                            && scene.heaven.noCollision(residentPig, residentPig.getBoundingBox()),
                    "A55_COPY_OCCUPANT_WAS_NOT_LIFTED at " + residentPig.position() + " above " + movableCell);
            helper.assertTrue(scene.heaven.getBlockState(blockedCell).isAir() && scene.heaven.getBlockState(roof).is(Blocks.BEDROCK)
                            && at(blocked, Vec3.atBottomCenterOf(blockedCell))
                            && scene.heaven.noCollision(blocked, blocked.getBoundingBox()),
                    "A55_COPY_BLOCKED_CELL_WAS_NOT_SKIPPED");
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "twoh_a55_global_cap", timeoutTicks = 160)
    public static void a55CopySharesTickBudget(GameTestHelper helper) throws IOException {
        var settings = new TwohRealm.CopySettings(2, 2, 5, 2, FIXTURE_COPY_MILLIS);
        var perimeter = copyOffsets(settings).stream().filter(pos -> horizontalDistanceSquared(pos) == 4).toList();
        verifyConcurrentCopies(helper, settings, perimeter, 160, true);
    }

    @GameTest(template = "empty", batch = "twoh_a55_global_load", timeoutTicks = COPY_LOAD_TIMEOUT_TICKS)
    public static void a55DefaultBudgetWithConcurrentCopies(GameTestHelper helper) throws IOException {
        var settings = TwohRealm.CopySettings.DEFAULT;
        verifyConcurrentCopies(helper, settings, copyTerrainMarkers(settings), COPY_LOAD_TIMEOUT_TICKS, false);
    }

    private static List<BlockPos> copyTerrainMarkers(TwohRealm.CopySettings settings) {
        var markers = new ArrayList<BlockPos>();
        for (int y = -settings.depth(); y <= settings.height(); y++) {
            for (int x = 7; x <= 23; x++) {
                for (int z = -12; z <= 4; z++) {
                    if (y <= 0 || y % 6 == 0 || x == 7 || x == 23 || z == -12 || z == 4) {
                        markers.add(new BlockPos(x, y, z));
                    }
                }
            }
        }
        return markers;
    }

    private static void verifyConcurrentCopies(GameTestHelper helper, TwohRealm.CopySettings settings, List<BlockPos> markers,
            int timeoutTicks, boolean expectSpill) throws IOException {
        var scene = new Scene(helper);
        var first = scene.caster();
        var second = scene.caster(scene.origin.add(80, 0, 0));
        for (var pos : markers) {
            scene.setCopySource(first.blockPosition(), pos, Blocks.GOLD_BLOCK.defaultBlockState());
            scene.setCopySource(second.blockPosition(), pos, Blocks.IRON_BLOCK.defaultBlockState());
        }
        var light = List.of(BlockPos.ZERO);
        scene.setCopySource(first.blockPosition(), BlockPos.ZERO, Blocks.AIR.defaultBlockState());
        scene.setCopySource(second.blockPosition(), BlockPos.ZERO, Blocks.AIR.defaultBlockState());
        var firstStart = scene.pressRealityCopy(first, settings);
        var secondStart = scene.pressRealityCopy(second, settings);
        helper.assertTrue(!firstStart.sessionId().equals(secondStart.sessionId()) && firstStart.edgeSeed() != secondStart.edgeSeed(),
                "A55_COPY_CONCURRENT_SESSION_IDENTITY");
        var firstVolume = assertCopyVolume(helper, firstStart);
        var secondVolume = assertCopyVolume(helper, secondStart);
        var samples = new Object() {
            int firstProcessed;
            int secondProcessed;
            int firstOpenSample;
            int secondOpenSample;
            int peakProcessed;
            int overlappingPreparationTicks;
            int firstOverlappingWork;
            int secondOverlappingWork;
            boolean sawBudgetSpill;
        };
        for (int tick = 1; tick < timeoutTicks; tick++) {
            int sample = tick;
            helper.runAfterDelay(sample, () -> {
                var firstFrame = scene.copyProgress(first, "A55_COPY_CONCURRENT_FIRST_PROGRESS_DISAPPEARED");
                var secondFrame = scene.copyProgress(second, "A55_COPY_CONCURRENT_SECOND_PROGRESS_DISAPPEARED");
                int firstDelta = firstFrame.processed() - samples.firstProcessed;
                int secondDelta = secondFrame.processed() - samples.secondProcessed;
                int combined = firstDelta + secondDelta;
                helper.assertTrue(firstDelta >= 0 && secondDelta >= 0 && combined <= settings.blocksPerTick(),
                        "A55_COPY_GLOBAL_TICK_BUDGET processed " + combined + " cells at sample " + sample);

                if (combined > 0 && firstFrame.processed() < firstStart.total() && secondFrame.processed() < secondStart.total()) {
                    samples.overlappingPreparationTicks++;
                    samples.firstOverlappingWork += firstDelta;
                    samples.secondOverlappingWork += secondDelta;
                }
                samples.firstProcessed = firstFrame.processed();
                samples.secondProcessed = secondFrame.processed();
                samples.peakProcessed = Math.max(samples.peakProcessed, combined);
                samples.firstOpenSample = assertCopyAdmission(scene, first, firstStart, firstFrame, firstVolume, sample, samples.firstOpenSample);
                samples.secondOpenSample = assertCopyAdmission(scene, second, secondStart, secondFrame, secondVolume, sample, samples.secondOpenSample);
                assertCopyLightingOrder(scene, firstFrame, firstVolume, light);
                assertCopyLightingOrder(scene, secondFrame, secondVolume, light);
                samples.sawBudgetSpill |= sample >= EARLIEST_COPY_OPEN_SAMPLE
                        && (firstFrame.processed() < firstStart.total() || secondFrame.processed() < secondStart.total());
                if (samples.firstOpenSample != 0 && samples.secondOpenSample != 0) {
                    int firstPlaced = countCopyMarkers(scene.heaven, firstStart.arenaCenter(), markers, Blocks.GOLD_BLOCK);
                    int secondPlaced = countCopyMarkers(scene.heaven, secondStart.arenaCenter(), markers, Blocks.IRON_BLOCK);
                    helper.assertTrue(firstPlaced == markers.size() && secondPlaced == markers.size(),
                            "A55_COPY_CONCURRENT_MARKERS " + firstPlaced + " and " + secondPlaced + " of " + markers.size());
                    for (var frame : List.of(firstFrame, secondFrame)) assertCopyLight(helper, scene.heaven, frame.arenaCenter());
                    helper.assertTrue(samples.firstOverlappingWork > 0 && samples.secondOverlappingWork > 0,
                            "A55_COPY_CONCURRENT_LOAD_DID_NOT_OVERLAP " + samples.firstOverlappingWork + " and "
                                    + samples.secondOverlappingWork + " work units during " + samples.overlappingPreparationTicks + " shared ticks");
                    if (expectSpill) {
                        helper.assertValueEqual(samples.peakProcessed, settings.blocksPerTick(), "A55_COPY_GLOBAL_CAP_NOT_REACHED");
                        helper.assertTrue(samples.sawBudgetSpill
                                        && Math.max(samples.firstOpenSample, samples.secondOpenSample) > EARLIEST_COPY_OPEN_SAMPLE,
                                "A55_COPY_GLOBAL_SPILL_NOT_EXERCISED");
                    }
                    LogUtils.getLogger().info("A63 concurrent Reality Copy radius {} with caps {} ms and {} cells, "
                                    + "prepared {} geometry cells and {} total work units with peak {} work units per tick, "
                                    + "{} overlapping preparation ticks, transfers at samples {} and {}",
                            settings.radius(), settings.millisPerTick(), settings.blocksPerTick(),
                            firstVolume.geometryCells() + secondVolume.geometryCells(), firstFrame.processed() + secondFrame.processed(),
                            samples.peakProcessed, samples.overlappingPreparationTicks, samples.firstOpenSample, samples.secondOpenSample);
                    helper.succeed();
                }
            });
        }
    }

    private static int countCopyMarkers(ServerLevel level, BlockPos center, List<BlockPos> markers, Block block) {
        return (int) markers.stream().filter(pos -> level.getBlockState(center.offset(pos)).is(block)).count();
    }

    private record CopyVolume(int layerCells, int groundCells, int geometryCells) {}

    private static CopyVolume assertCopyVolume(GameTestHelper helper, CopyFrame start) {
        var shape = new RealmRealityCopy.Shape(start.radius(), start.depth(), start.height(), start.edgeSeed());
        int columns = 0;
        int lightColumns = 0;
        for (var pos : copyFloorOffsets(start.radius())) {
            if (shape.contains(BlockPos.ZERO, pos)) {
                columns++;
                if (pos.getX() % 6 == 0 && pos.getZ() % 6 == 0) lightColumns++;
            }
        }
        int geometryCells = columns * (start.depth() + start.height() + 1);
        int lightCells = lightColumns * (start.depth() / 6 + start.height() / 6 + 1);
        helper.assertValueEqual(start.total(), geometryCells + lightCells, "A55_COPY_WORK_UNIT_COUNT");
        return new CopyVolume(columns, columns * (start.depth() + 1), geometryCells);
    }

    private static int assertCopyAdmission(Scene scene, ServerPlayer owner, CopyFrame start, CopyFrame frame, CopyVolume volume,
            int sample, int openedSample) {
        var helper = scene.helper;
        scene.assertCopyIdentity(start, frame);
        helper.assertTrue(frame.phase() != CopyPhase.CANCEL && frame.processed() >= 0 && frame.processed() <= frame.total(),
                "A55_COPY_PROGRESS_INVALID");
        int expectedLayer = Math.min(start.height(), (Math.max(1, frame.processed()) - 1) / volume.layerCells() - start.depth());
        helper.assertValueEqual(frame.layer(), expectedLayer, "A55_COPY_LAYER_CELL_COUNT at sample " + sample);
        if (frame.phase() == CopyPhase.COMPLETE) scene.assertCopyReadyFrame(start, frame);
        if (frame.openedTicks() == -1) {
            helper.assertTrue(openedSample == 0 && owner.level() == scene.source && TwohRealm.ownSessionId(owner).isEmpty(),
                    "A63_COPY_TRANSFER_BEFORE_PREPARATION_COMPLETED");
            return 0;
        }
        scene.assertCopyAdmitted(owner, start);
        scene.assertCopyReadyFrame(start, frame);
        if (openedSample == 0) {
            helper.assertTrue(sample >= EARLIEST_COPY_OPEN_SAMPLE, "A55_COPY_ENTERED_BEFORE_26_TICKS");
            helper.assertValueEqual(frame.openedTicks(), 0, "A63_COPY_OPEN_TICKS_AT_TRANSFER");
            return sample;
        }
        return openedSample;
    }

    private static void assertCopyLightingOrder(Scene scene, CopyFrame frame, CopyVolume volume, List<BlockPos> lights) {
        if (frame.processed() >= volume.geometryCells()) return;
        for (var offset : lights) {
            var pos = frame.arenaCenter().offset(offset);
            scene.helper.assertTrue(scene.heaven.getBlockState(pos).isAir(), "A55_COPY_LIGHT_BEFORE_GEOMETRY at " + offset);
        }
    }

    private static void assertCopyLight(GameTestHelper helper, ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        helper.assertTrue(state.is(Blocks.LIGHT) && state.getLightEmission(level, pos) == 12
                        && state.getCollisionShape(level, pos).isEmpty(),
                "A55_COPY_LIGHT_LEVEL_12 at " + pos);
    }

    private static List<BlockPos> copyFloorOffsets(int radius) {
        return BlockPos.betweenClosedStream(new BlockPos(-radius, -1, -radius), new BlockPos(radius, -1, radius))
                .map(BlockPos::immutable).toList();
    }

    private static int horizontalDistanceSquared(BlockPos pos) {
        return pos.getX() * pos.getX() + pos.getZ() * pos.getZ();
    }

    private static List<BlockPos> copyOffsets(TwohRealm.CopySettings settings) {
        int radius = settings.radius();
        return BlockPos.betweenClosedStream(new BlockPos(-radius, -settings.depth(), -radius),
                        new BlockPos(radius, settings.height(), radius))
                .filter(pos -> horizontalDistanceSquared(pos) <= radius * radius)
                .map(BlockPos::immutable).toList();
    }

    private static List<BlockPos> copyMarkerOffsets() {
        return copyOffsets(COPY_SETTINGS).stream().filter(pos -> pos.getY() < 0 || pos.getX() != 0 || pos.getZ() != 0).toList();
    }

    private static ChestBlockEntity chest(GameTestHelper helper, ServerLevel level, BlockPos pos) {
        // Copied inventories are hidden from normal interactions, but their empty BE still exists in the chunk.
        var entity = level.getChunkAt(pos).getBlockEntity(pos);
        helper.assertTrue(entity instanceof ChestBlockEntity, "Expected an actual chest block entity at " + pos);
        return (ChestBlockEntity) entity;
    }

    private static void useBlock(ServerPlayer player, ServerLevel level, BlockPos pos) {
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    private static void shiftClickHeldItem(ServerPlayer player, ServerLevel level, BlockPos pos) {
        useBlock(player, level, pos);
        var menu = player.containerMenu;
        if (menu == player.inventoryMenu) return;
        try {
            var inventory = player.getInventory();
            var slot = menu.slots.stream()
                    .filter(candidate -> candidate.container == inventory && candidate.getContainerSlot() == inventory.selected)
                    .findFirst().orElseThrow();
            menu.clicked(slot.index, 0, ClickType.QUICK_MOVE, player);
        } finally {
            player.closeContainer();
        }
    }

    private static void pushFromHopper(GameTestHelper helper, ServerLevel level, BlockPos chest, boolean allowed) {
        var pos = chest.above();
        var state = Blocks.HOPPER.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var entity = level.getBlockEntity(pos);
        helper.assertTrue(entity instanceof HopperBlockEntity, "The Reality Copy fixture could not place a hopper");
        var hopper = (HopperBlockEntity) entity;
        try {
            hopper.setItem(0, new ItemStack(Items.IRON_INGOT));
            HopperBlockEntity.pushItemsTick(level, pos, state, hopper);
            helper.assertTrue(allowed ? hopper.getItem(0).isEmpty() : hopper.getItem(0).is(Items.IRON_INGOT),
                    allowed ? "The ordinary hopper did not transfer its item" : "A55_CHEST_HOPPER_CONSUMED_ITEM");
        } finally {
            hopper.clearContent();
            level.removeBlock(pos, false);
        }
    }

    private static boolean at(Entity entity, Vec3 position) {
        return entity.position().distanceToSqr(position) < 1.0E-6;
    }

    private static LevelStem readHeavenStem(ServerLevel source) throws IOException {
        var server = source.getServer();
        var path = TwohRealm.DIMENSION.location().withPrefix("dimension/").withSuffix(".json");
        try (var reader = server.getResourceManager().openAsReader(path)) {
            var ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
            return LevelStem.CODEC.parse(ops, JsonParser.parseReader(reader)).getOrThrow();
        }
    }

    @SuppressWarnings("deprecation")
    public static ServerLevel heavenLevel(ServerLevel source) throws IOException {
        var server = source.getServer();
        var existing = server.getLevel(TwohRealm.DIMENSION);
        if (existing != null) {
            return existing;
        }
        if (!(server instanceof GameTestServer)) {
            throw new IllegalStateException("Missing the Heaven datapack dimension");
        }
        // The vanilla GameTest server bakes the flat world preset without datapack dimensions.
        var stem = readHeavenStem(source);
        var storage = LevelStorageSource.createDefault(server.getWorldPath(LevelResource.ROOT).resolve("twoh-realm-fixture"))
                .createAccess("heaven");
        var world = server.getWorldData();
        var heaven = new ServerLevel(server, Util.backgroundExecutor(), storage, new DerivedLevelData(world, world.overworldData()),
                TwohRealm.DIMENSION, stem, LoggerChunkProgressListener.createCompleted(), false, 0L, List.of(), false,
                source.getRandomSequences());
        server.forgeGetWorldMap().put(TwohRealm.DIMENSION, heaven);
        server.markWorldsDirty();
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(heaven));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            if (event.getServer() == server) {
                try {
                    storage.close();
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            }
        });
        return heaven;
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel source;
        private final ServerLevel heaven;
        private final Vec3 origin;
        private final List<UUID> mobs = new ArrayList<>();
        private final List<Entity> directlySpawned = new ArrayList<>();
        private final List<TwohMockPlayer> casters = new ArrayList<>();
        private final Map<BlockPos, BlockState> originalCopySource = new LinkedHashMap<>();
        private Supplier<TwohRealm.CopySettings> priorCopySettings;
        private Consumer<EntityJoinLevelEvent> heavenJoinWitness;
        private Consumer<EntityTravelToDimensionEvent> heavenTravelWitness;
        private TwohMockPlayer caster;

        private Scene(GameTestHelper helper) throws IOException {
            this.helper = helper;
            source = helper.getLevel();
            heaven = heavenLevel(source);
            origin = helper.absoluteVec(new Vec3(0.5, 6, 0.5));
            helper.testInfo.addListener(this);
        }

        private TwohMockPlayer caster() {
            caster = caster(origin);
            return caster;
        }

        private TwohMockPlayer caster(Vec3 position) {
            var owner = player(position);
            casters.add(owner);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            var power = PowerClass.STAND.attachGet(owner);
            helper.assertTrue(StandPowerTransitions.insert(power, new StandInstance(type)).applied()
                    && type.summon(owner, power), "Realm fixture could not summon TWOH");
            power.setStamina(power.getMaxStamina());
            return owner;
        }

        private TwohMockPlayer player(Vec3 position) {
            var player = new TwohMockPlayer(helper);
            player.setPos(position);
            player.setNoGravity(true);
            source.addNewPlayer(player);
            helper.assertTrue(source.getEntity(player.getUUID()) == player, "Realm fixture could not track its mock player");
            return player;
        }

        private Pig pig(Vec3 position) {
            source.getChunkAt(BlockPos.containing(position));
            var pig = helper.spawnWithNoFreeWill(EntityType.PIG, helper.relativeVec(position));
            pig.setNoGravity(true);
            helper.assertTrue(source.getEntity(pig.getUUID()) == pig, "Realm fixture could not track its pig");
            mobs.add(pig.getUUID());
            return pig;
        }

        private Optional<Arena> savedArena(ServerPlayer owner) {
            return RealmRecovery.get(source.getServer()).arenas().stream()
                    .filter(arena -> arena.caster().equals(owner.getUUID())).findFirst();
        }

        private boolean isHeld(Arena arena) {
            var distance = (RealmTicketAccess) heaven.getChunkSource().chunkMap.getDistanceManager();
            return distance.twoh$tickets(new ChunkPos(BlockPos.containing(arena.centre())).toLong()).stream()
                    .anyMatch(ticket -> ticket.getType().toString().equals("rotp_twoh_realm"));
        }

        private BlockPos setCopySource(BlockPos offset, BlockState state) {
            return setCopySource(BlockPos.containing(origin), offset, state);
        }

        private BlockPos setCopySource(BlockPos center, BlockPos offset, BlockState state) {
            var pos = center.offset(offset);
            var previous = source.getBlockState(pos);
            helper.assertTrue(!previous.hasBlockEntity(), "A55 fixture would overwrite a source block entity at " + pos);
            originalCopySource.putIfAbsent(pos, previous);
            source.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            helper.assertValueEqual(source.getBlockState(pos), state, "A55 source fixture at " + pos);
            return pos;
        }

        private void pressRealm(boolean variation) {
            pressRealm(caster, variation, COPY_SETTINGS);
        }

        private void pressRealm(TwohMockPlayer owner, boolean variation, TwohRealm.CopySettings settings) {
            if (priorCopySettings == null) priorCopySettings = TwohRealm.configureRealityCopy(() -> settings);
            giveCopyFixtureAbsorbedHeart(owner);
            TwohSoulEnergy.set(owner, 250);
            var key = variation ? TwohRealm.COPY_ABILITY_NAME : TwohRealm.ABILITY_NAME;
            var ability = PowerClass.STAND.get(owner).getMoveset().getAbility(key);
            helper.assertTrue(ability instanceof RealmAbility, "A55_REALM_MOVE_MISSING " + key);
            if (!variation) RealmArrivalFixtures.warmNextCast(owner);
            ability.onKeyPress(owner.level(), owner, null, InputMethod.CLICK, 0.0F, BufferingState.clickOnly());
        }

        @SuppressWarnings("unchecked")
        private static void giveCopyFixtureAbsorbedHeart(TwohMockPlayer owner) {
            var absorbed = NeoForgeRegistries.ATTACHMENT_TYPES.get(
                    ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse"));
            if (absorbed != null) {
                owner.setData((AttachmentType<Set<ResourceLocation>>) absorbed,
                        Set.of(ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_heart")));
            }
        }

        private CopyFrame pressRealityCopy() {
            return pressRealityCopy(COPY_SETTINGS);
        }

        private CopyFrame pressRealityCopy(TwohRealm.CopySettings settings) {
            return pressRealityCopy(caster, settings);
        }

        private CopyFrame pressRealityCopy(TwohMockPlayer owner, TwohRealm.CopySettings settings) {
            RealmRadius.setPreference(owner, settings.equals(TwohRealm.CopySettings.DEFAULT) ? 38 : 45);
            var sourceCenter = owner.blockPosition();
            pressRealm(owner, true, settings);
            var start = copyProgress(owner, "A55_VARIATION_PRESS_DID_NOT_START_COPY");
            int requestedRadius = settings.radius() == 0 ? TwohRealm.CopySettings.DEFAULT.radius() : settings.radius();
            int expectedRadius = Math.min(requestedRadius, RealmRadius.resolve(owner));
            helper.assertTrue(start.phase() == CopyPhase.START && start.processed() == 0
                            && start.openedTicks() == -1 && start.layer() == -start.depth()
                            && (start.edgeSeed() != 0 || settings.equals(REFERENCE_COPY_SETTINGS))
                            && start.sourceCenter().equals(sourceCenter)
                            && start.sourceDimension().equals(source.dimension().location())
                            && start.radius() == expectedRadius && start.depth() == settings.depth()
                            && start.height() == settings.height(),
                    "A55_COPY_START_FRAME");
            // Keep fixture chunk generation outside the measured server ticks.
            warmCopyChunks(source, start.sourceCenter(), start.radius());
            warmCopyChunks(heaven, start.arenaCenter(), start.radius());
            return start;
        }

        private CopyFrame copyProgress(String failure) {
            return copyProgress(caster, failure);
        }

        private CopyFrame copyProgress(ServerPlayer owner, String failure) {
            var progress = TwohRealm.realityCopyProgress(owner);
            helper.assertTrue(progress.isPresent(), failure);
            return progress.orElseThrow();
        }

        private void assertCopyIdentity(CopyFrame start, CopyFrame frame) {
            helper.assertTrue(start.sessionId().equals(frame.sessionId()) && start.total() == frame.total()
                            && start.edgeSeed() == frame.edgeSeed() && start.radius() == frame.radius()
                            && start.depth() == frame.depth() && start.height() == frame.height()
                            && start.sourceDimension().equals(frame.sourceDimension())
                            && start.sourceCenter().equals(frame.sourceCenter()) && start.arenaCenter().equals(frame.arenaCenter()),
                    "A55_COPY_SESSION_CHANGED");
        }

        private void assertCopyAdmitted(ServerPlayer owner, CopyFrame start) {
            RealmArrivalFixtures.awaitPaced(heaven, () -> helper.assertTrue(owner.level() == heaven
                            && TwohRealm.ownSessionId(owner).equals(Optional.of(start.sessionId())),
                    "A55_COPY_TELEPORT_NOT_ADMITTED"));
        }

        private void assertCopyComplete(ServerPlayer owner, CopyFrame start) {
            assertCopyAdmitted(owner, start);
            var complete = copyProgress(owner, "A55_COPY_COMPLETE_FRAME_MISSING");
            assertCopyIdentity(start, complete);
            helper.assertTrue(complete.openedTicks() >= 0, "A63_COPY_ADMITTED_WITHOUT_OPEN_FRAME");
            assertCopyReadyFrame(start, complete);
        }

        private void assertCopyReadyFrame(CopyFrame start, CopyFrame frame) {
            helper.assertTrue(frame.phase() == CopyPhase.COMPLETE && frame.processed() == start.total()
                            && frame.layer() == start.height(),
                    "A63_COPY_NOT_COMPLETE_ON_TRANSFER");
        }

        private void positionCopyPlayer(ServerPlayer player, Vec3 position) {
            helper.assertTrue(player.teleportTo(heaven, position.x, position.y, position.z, Set.of(), player.getYRot(), player.getXRot())
                            && at(player, position),
                    "A55_COPY_PLAYER_FIXTURE_POSITION expected " + position + " but was " + player.position());
            player.setNoGravity(true);
            player.setDeltaMovement(Vec3.ZERO);
        }

        private static void warmCopyChunks(ServerLevel level, BlockPos center, int radius) {
            for (int x = (center.getX() - radius) >> 4; x <= (center.getX() + radius) >> 4; x++) {
                for (int z = (center.getZ() - radius) >> 4; z <= (center.getZ() + radius) >> 4; z++) {
                    level.getChunk(x, z);
                }
            }
        }

        private void watchHeavenJoins(Consumer<EntityJoinLevelEvent> witness) {
            heavenJoinWitness = witness;
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, witness);
        }

        private void watchHeavenTravel(Consumer<EntityTravelToDimensionEvent> witness) {
            heavenTravelWitness = witness;
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, witness);
        }

        private void cleanup() {
            if (heavenJoinWitness != null) {
                NeoForge.EVENT_BUS.unregister(heavenJoinWitness);
                heavenJoinWitness = null;
            }
            if (heavenTravelWitness != null) {
                NeoForge.EVENT_BUS.unregister(heavenTravelWitness);
                heavenTravelWitness = null;
            }
            try {
                for (var owner : casters) {
                    if (TwohRealm.isInOwnRealm(owner)) RealmService.back(owner);
                }
                originalCopySource.forEach((pos, state) -> {
                    if (source.getBlockEntity(pos) instanceof Container inventory) inventory.clearContent();
                    source.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                });
                for (var entity : directlySpawned) {
                    if (!entity.isRemoved()) entity.discard();
                }
                for (var level : List.of(source, heaven)) {
                    for (var id : mobs) {
                        var entity = level.getEntity(id);
                        if (entity != null) {
                            entity.discard();
                        }
                    }
                }
            } finally {
                if (priorCopySettings != null) TwohRealm.configureRealityCopy(priorCopySettings);
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { cleanup(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { cleanup(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) { cleanup(); }
    }
}
