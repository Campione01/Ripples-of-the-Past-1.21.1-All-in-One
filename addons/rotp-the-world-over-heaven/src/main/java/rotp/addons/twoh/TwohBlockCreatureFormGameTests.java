package rotp.addons.twoh;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteArmedPayload;
import rotp.addons.twoh.net.OverwriteChargeV2Payload;
import rotp.addons.twoh.net.OverwriteClientPayloads.Arm;
import rotp.addons.twoh.net.OverwritePagePayload;
import rotp.addons.twoh.net.OverwriteQuotes;
import rotp.addons.twoh.net.OverwriteWire.*;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteReach;
import rotp.addons.twoh.overwrite.OverwriteTargetLock;
import rotp.addons.twoh.overwrite.conversion.VesselLocations;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.realm.RealmArrivalFixtures;
import rotp.addons.twoh.realm.RealmService;
import rotp.core.api.history.SilentBlocks;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohBlockCreatureFormGameTests {
    private static final TargetRef CROSSHAIR = new TargetRef(TargetKind.CROSSHAIR, -1);
    private static final long SOULS = 1_000;
    private static final Set<ResourceLocation> ALL_PARTS = Set.of(
            TwohCorpseLimits.part("ears"), TwohCorpseLimits.part("left_eye"), TwohCorpseLimits.part("head"),
            TwohCorpseLimits.part("heart"), TwohCorpseLimits.part("left_arm"), TwohCorpseLimits.part("right_arm"),
            TwohCorpseLimits.part("legs"), TwohCorpseLimits.part("thorax"), TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("right_eye"));
    private static final Set<ResourceLocation> PARTIAL_PARTS = Set.of(
            TwohCorpseLimits.part("spine"), TwohCorpseLimits.part("heart"), TwohCorpseLimits.part("left_arm"));

    private TwohBlockCreatureFormGameTests() {}

    @GameTest(template = "empty", batch = "twoh_block_creature_form", timeoutTicks = 400)
    public static void h1d23TruthPageChangesLockedGrassBlockIntoOneLivingPig(GameTestHelper helper) {
        var scene = new Scene(helper);
        var payloads = new ArrayList<CustomPacketPayload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                payloads.add(custom.payload());
            }
        });
        var connection = player.connection.getConnection();
        NetworkRegistry.configureMockConnection(connection);
        NetworkRegistry.onMinecraftRegister(connection,
                Set.of(OverwriteQuotes.Request.TYPE.id(), OverwriteQuotes.Reply.TYPE.id()));
        helper.assertTrue(player.connection.hasChannel(OverwriteQuotes.Reply.TYPE),
                "H1-D23 quote reply channel is unavailable");

        player.setPos(helper.absoluteVec(new Vec3(2.5, 11, 2.5)));
        var power = PowerClass.STAND.attachGet(player);
        var type = TheWorldOverHeavenAddon.TWOH.get();
        power.setStand(type);
        helper.assertTrue(type.summon(player, power), "H1-D23 could not summon TWOH");
        var stand = power.getSummonedStandEntity();
        helper.assertTrue(stand != null, "H1-D23 TWOH has no summoned entity");
        stand.setManuallyControlled(true);

        boolean restricted = TwohCorpseLimits.restrictionsEnabled();
        if (restricted) {
            publishAbsorbedParts(helper, player, ALL_PARTS, 20);
        }
        TwohSoulEnergy.set(player, SOULS);
        scene.level.setBlockAndUpdate(scene.target, scene.grass);
        aim(stand, scene.target);

        var runtime = new TwohOverwriteRuntime();
        helper.assertTrue(runtime.openPage(player), "H1-D23 could not open the Truth Page");
        var page = last(payloads, OverwritePagePayload.class);
        helper.assertTrue(page != null && page.crosshair() != null && page.crosshair().present()
                        && page.crosshair().kind() == CrosshairKind.BLOCK && scene.target.equals(page.crosshair().position()),
                "H1-D23 the Truth Page did not lock the looked-at grass block");

        int formIndex = OverwriteDefinitions.current().indexOf(TheWorldOverHeavenAddon.id("form"));
        helper.assertTrue(formIndex >= 0, "H1-D23 FORM is missing from the live catalogue");
        var result = new ResultRef(FormKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getId(EntityType.PIG), 1);
        var operation = new Operation(formIndex, TargetMode.CROSSHAIR, 0, -1, -1, false, result, -1);
        var selection = new OverwriteQuotes.Selection(CROSSHAIR, operation);
        var fullQuote = quote(helper, player, payloads, page.nonce(), selection, 1);
        helper.assertTrue(fullQuote.status() == Code.OK && fullQuote.souls() > 0,
                "H1-D23 a reachable grass block must quote a positive cost for a living pig at full power: " + fullQuote);

        helper.assertValueEqual(fullQuote.souls(), 15L, "H1-D23 default MATTER to LIFE price for one pig");
        var front = new OverwriteQuotes.Selection(new TargetRef(TargetKind.CROSSHAIR_FRONT, -1),
                new Operation(formIndex, TargetMode.CROSSHAIR_FRONT, 0, -1, -1, false, result, -1));
        helper.assertValueEqual(quote(helper, player, payloads, page.nonce(), front, 2).status(),
                Code.FORM_FORBIDDEN, "H1-D23 an unlocked but unsupported empty-to-creature form");
        checkDroppedSource(helper, scene, player, Code.FORM_FORBIDDEN);
        var inscription = new Arm(page.nonce(), CROSSHAIR, operation, -1);
        if (restricted) {
            publishAbsorbedParts(helper, player, PARTIAL_PARTS, 40);
            var partialQuote = quote(helper, player, payloads, page.nonce(), selection, 3);
            helper.assertValueEqual(partialQuote.status(), Code.CORPSE_ALL_NINE_REQUIRED,
                    "H1-D23 the living form quote with spine and three parts");
            dispatch(player, inscription);
            var denied = last(payloads, OverwriteArmedPayload.class);
            helper.assertTrue(denied != null && denied.assignments().isEmpty()
                            && denied.skipped().equals(List.of(new ArmSkip(CROSSHAIR, Code.CORPSE_ALL_NINE_REQUIRED))),
                    "H1-D23 the living form arm must require all ten with only spine and three parts: " + denied);
            helper.assertValueEqual(quote(helper, player, payloads, page.nonce(), front, 4).status(),
                    Code.CORPSE_ALL_NINE_REQUIRED, "H1-D23 an empty-to-creature form below ten");
            checkDroppedSource(helper, scene, player, Code.CORPSE_ALL_NINE_REQUIRED);
            publishAbsorbedParts(helper, player, ALL_PARTS, 60);
        }
        scene.assertUnchanged(player, "Quote and rejected arm");

        long price = fullQuote.souls();
        int ticks = armAndStartCharge(helper, runtime, scene, player, payloads, inscription, result, price);
        helper.runAfterDelay(ticks + 1, () -> {
            aim(stand, scene.target);
            helper.assertTrue(runtime.tickCharge(player), "H1-D23 the charge ended before the spawn veto");
            var vetoed = new ArrayList<Entity>();
            Consumer<EntityJoinLevelEvent> veto = event -> {
                if (event.getLevel() == scene.level && event.getEntity().getType() == EntityType.PIG
                        && scene.bounds.contains(event.getEntity().position())) {
                    vetoed.add(event.getEntity());
                    event.setCanceled(true);
                }
            };
            NeoForge.EVENT_BUS.addListener(veto);
            try {
                runtime.releaseCharge(player, true);
            } finally {
                NeoForge.EVENT_BUS.unregister(veto);
            }
            helper.assertValueEqual(vetoed.size(), 1, "H1-D23 native pig spawn attempts before veto");
            assertResult(helper, payloads, scene.target, ResultCode.REFUSED);
            scene.assertUnchanged(player, "Vetoed pig spawn");

            int retryTicks = armAndStartCharge(helper, runtime, scene, player, payloads, inscription, result, price);
            helper.runAfterDelay(retryTicks + 1, () -> {
                aim(stand, scene.target);
                helper.assertTrue(runtime.tickCharge(player), "H1-D23 the retry ended before release");
                runtime.releaseCharge(player, true);
                assertResult(helper, payloads, scene.target, ResultCode.SUCCESS);
                runtime.releaseCharge(player, true);

                var output = scene.outputs();
                helper.assertTrue(scene.level.isEmptyBlock(scene.target) && output.size() == 1
                                && output.getFirst() instanceof Pig pig && pig.isAlive()
                                && pig.getHealth() > 0 && pig.getHealth() == pig.getMaxHealth()
                                && pig.position().distanceToSqr(Vec3.atBottomCenterOf(scene.target)) < 1.0E-8,
                        "H1-D23 one living, full-health pig must replace the grass block at its bottom center: " + output);
                helper.assertValueEqual(TwohSoulEnergy.get(player), SOULS - price,
                        "H1-D23 the quoted cost is paid exactly once");
                var pig = output.getFirst();
                helper.assertValueEqual(TwohSoulEnergy.createdBy(pig).orElse(null), player.getUUID(),
                        "H1-D23 the pig counts as this user's created creature");
                var savedLimit = TwohConfig.value(TwohConfig.MAX_CREATED_ENTITIES_PER_AUTHOR);
                TwohConfig.MAX_CREATED_ENTITIES_PER_AUTHOR.set(1);
                try {
                    scene.level.setBlockAndUpdate(scene.target, scene.grass);
                    helper.assertValueEqual(quote(helper, player, payloads, page.nonce(), selection, 5).status(),
                            Code.LIMIT_REACHED, "H1-D23 a live created pig occupies the only slot");
                    pig.discard();
                    helper.assertValueEqual(quote(helper, player, payloads, page.nonce(), selection, 6).status(),
                            Code.OK, "H1-D23 removing the created pig frees the slot");
                } finally {
                    TwohConfig.MAX_CREATED_ENTITIES_PER_AUTHOR.set(savedLimit);
                }
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", batch = "twoh_realm_block_creature")
    public static void realmBlockFormBindsTemporaryCreatureAndLeavesPermanentFree(GameTestHelper helper) throws IOException {
        var payloads = new ArrayList<CustomPacketPayload>();
        var player = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                payloads.add(custom.payload());
            }
        });
        NetworkRegistry.configureMockConnection(player.connection.getConnection());
        TwohRealmGameTests.heavenLevel(helper.getLevel());
        player.setPos(helper.absoluteVec(new Vec3(0.5, 6, 0.5)));
        player.setNoGravity(true);
        helper.getLevel().addNewPlayer(player);
        var standType = TheWorldOverHeavenAddon.TWOH.get();
        var power = PowerClass.STAND.attachGet(player);
        power.setStand(standType);
        Pig temporary = null;
        Pig permanent = null;
        try {
            helper.assertTrue(RealmArrivalFixtures.sendPrepared(List.of(player), 45), "Could not open the block FORM realm");
            var realm = TwohRealm.ownSessionId(player).orElseThrow();
            helper.assertTrue(standType.summon(player, power), "Could not summon TWOH in the block FORM realm");
            var stand = power.getSummonedStandEntity();
            stand.setManuallyControlled(true);
            if (TwohCorpseLimits.restrictionsEnabled()) {
                publishAbsorbedParts(helper, player, ALL_PARTS, 20);
            }
            TwohSoulEnergy.set(player, SOULS);
            var origin = player.blockPosition();
            temporary = castRealmBlockForm(helper, player, stand, payloads, origin.offset(5, 1, 0), false);
            permanent = castRealmBlockForm(helper, player, stand, payloads, origin.offset(5, 1, 5), true);
            helper.assertTrue(TwohSoulEnergy.realmBinding(temporary).filter(realm::equals).isPresent(),
                    "The block FORM did not bind the temporary creature to the active arena");
            helper.assertTrue(TwohSoulEnergy.realmBinding(permanent).isEmpty(),
                    "The permanent block FORM creature acquired a realm binding");
            helper.assertTrue(RealmService.back(player), "Could not end the block FORM realm");
            helper.assertTrue(temporary.isRemoved() && helper.getLevel().getEntity(temporary.getUUID()) == null,
                    "The creature from a temporary block FORM escaped on realm close");
            helper.assertTrue(helper.getLevel().getEntity(permanent.getUUID()) instanceof Pig,
                    "The permanent creature did not return with ordinary entities");
        } finally {
            RealmService.back(player);
            var source = helper.getLevel();
            if (temporary != null) temporary.discard();
            if (permanent != null) {
                var returned = source.getEntity(permanent.getUUID());
                if (returned != null) returned.discard();
                permanent.discard();
            }
        }
        helper.succeed();
    }

    private static Pig castRealmBlockForm(GameTestHelper helper, TwohMockPlayer player, StandEntity stand,
            List<CustomPacketPayload> payloads, BlockPos target, boolean permanent) {
        var level = player.serverLevel();
        var prior = level.getBlockState(target);
        level.setBlockAndUpdate(target, Blocks.GRASS_BLOCK.defaultBlockState());
        try {
            aim(stand, target);
            var lock = OverwriteTargetLock.capture(level, player, stand);
            helper.assertTrue(lock != null && target.equals(lock.selection().position()),
                    "Could not lock the block in the live realm");
            var bound = TwohOverwriteRuntime.Bound.object(TargetKind.CROSSHAIR, lock);
            var result = new TwohOverwriteOrder.ResultSelection(FormKind.ENTITY, EntityType.getKey(EntityType.PIG), 1);
            var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.CROSSHAIR,
                    0, "", "", permanent, null, result);
            var quote = TwohOverwriteRuntime.check(player, bound, order);
            helper.assertTrue(quote.code() == Code.OK && quote.cost() == 15L,
                    "The realm block conversion must keep the normal block price: " + quote);
            var runtime = new TwohOverwriteRuntime();
            var assignments = TwohOverwriteRuntime.state(player).assignments;
            assignments.clear();
            assignments.put(bound, order);
            helper.assertTrue(runtime.startCharge(player), "Could not charge the block FORM in the realm");
            var start = last(payloads, OverwriteChargeV2Payload.class);
            helper.assertTrue(start != null && start.phase() == ChargePhase.START, "Missing block FORM charge");
            var clock = player.server.getWorldData().overworldData();
            long now = clock.getGameTime();
            var pigs = new ArrayList<Pig>();
            Consumer<EntityJoinLevelEvent> observe = event -> {
                if (event.getLevel() == level && event.getEntity() instanceof Pig pig && target.equals(pig.blockPosition())) {
                    pigs.add(pig);
                }
            };
            NeoForge.EVENT_BUS.addListener(observe);
            try {
                clock.setGameTime(now + start.requiredTicks());
                runtime.releaseCharge(player, true);
            } finally {
                NeoForge.EVENT_BUS.unregister(observe);
                clock.setGameTime(now);
            }
            assertResult(helper, payloads, target, ResultCode.SUCCESS);
            helper.assertTrue(level.isEmptyBlock(target) && pigs.size() == 1, "Block FORM did not place exactly one pig");
            Pig pig = pigs.getFirst();
            helper.assertTrue(VesselLocations.entityAt(level, VesselLocations.entity(pig)) == pig,
                    "The spawned pig was missing from the native entity section");
            return pig;
        } finally {
            if (level.getBlockState(target) != prior) SilentBlocks.set(level, target, prior);
        }
    }

    private static void checkDroppedSource(GameTestHelper helper, Scene scene, TwohMockPlayer player, Code expected) {
        var point = Vec3.atCenterOf(scene.target.west());
        var dropped = new ItemEntity(scene.level, point.x, point.y, point.z, Items.STICK.getDefaultInstance());
        helper.assertTrue(scene.level.addFreshEntity(dropped), "H1-D23 dropped-source fixture spawn");
        try {
            var hit = new OverwriteReach.Target(CrosshairKind.ENTITY, EntityType.getKey(EntityType.ITEM),
                    null, null, dropped.getUUID(), point, 0);
            var target = new OverwriteTargetLock(scene.level.dimension(), hit, null);
            var bound = TwohOverwriteRuntime.Bound.object(TargetKind.CROSSHAIR, target);
            var result = new TwohOverwriteOrder.ResultSelection(FormKind.ENTITY, EntityType.getKey(EntityType.PIG), 1);
            var order = new TwohOverwriteOrder(TheWorldOverHeavenAddon.id("form"), TargetMode.CROSSHAIR,
                    0, "", "", false, null, result);
            helper.assertValueEqual(TwohOverwriteRuntime.check(player, bound, order).code(),
                    expected, "H1-D23 dropped item to creature refusal");
        } finally {
            dropped.discard();
        }
    }

    @SuppressWarnings("unchecked")
    private static void publishAbsorbedParts(GameTestHelper helper, TwohMockPlayer player,
            Set<ResourceLocation> parts, int tick) {
        var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "absorbed_saint_corpse");
        var attachment = (AttachmentType<Set<ResourceLocation>>) NeoForgeRegistries.ATTACHMENT_TYPES.get(key);
        helper.assertTrue(attachment != null, "H1-D23 the D4C absorbed corpse attachment is unavailable");
        player.setData(attachment, parts);
        player.tickCount = tick;
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        helper.assertValueEqual(CorpsePower.partIds(player), parts, "H1-D23 exact D4C published parts");
        helper.assertValueEqual(CorpsePower.absorbedParts(player), parts.size(), "H1-D23 exact D4C absorbed part count");
    }

    private static OverwriteQuotes.Quote quote(GameTestHelper helper, TwohMockPlayer player,
            List<CustomPacketPayload> payloads, SessionNonce nonce, OverwriteQuotes.Selection selection, int id) {
        dispatch(player, new OverwriteQuotes.Request(nonce, id, List.of(selection)));
        var reply = last(payloads, OverwriteQuotes.Reply.class);
        helper.assertTrue(reply != null && reply.nonce().equals(nonce) && reply.requestId() == id
                        && reply.quotes().size() == 1 && reply.quotes().getFirst().selection().equals(selection),
                "H1-D23 the server did not answer the matching FORM quote request: " + reply);
        return reply.quotes().getFirst();
    }

    private static int armAndStartCharge(GameTestHelper helper, TwohOverwriteRuntime runtime, Scene scene,
            TwohMockPlayer player, List<CustomPacketPayload> payloads, Arm inscription, ResultRef result, long price) {
        dispatch(player, inscription);
        var armed = last(payloads, OverwriteArmedPayload.class);
        helper.assertTrue(armed != null && armed.skipped().isEmpty() && armed.assignments().size() == 1
                        && isLockedBlock(armed.assignments().getFirst().target(), scene.target)
                        && result.equals(armed.assignments().getFirst().operation().result()),
                "H1-D23 the pig inscription did not arm the locked grass block: " + armed);

        helper.assertTrue(runtime.startCharge(player), "H1-D23 the pig inscription could not begin charging");
        var start = last(payloads, OverwriteChargeV2Payload.class);
        helper.assertTrue(start != null && start.phase() == ChargePhase.START && start.entries().size() == 1
                        && isLockedBlock(start.entries().getFirst().target(), scene.target)
                        && start.cost() == price && start.requiredTicks() > 0,
                "H1-D23 the charge must carry the matching block and quoted cost: " + start);
        return start.requiredTicks();
    }

    private static void assertResult(GameTestHelper helper, List<CustomPacketPayload> payloads,
            BlockPos target, ResultCode expected) {
        var end = last(payloads, OverwriteChargeV2Payload.class);
        helper.assertTrue(end != null && end.phase() == ChargePhase.END && end.results().size() == 1
                        && isLockedBlock(end.results().getFirst().target(), target)
                        && end.results().getFirst().code() == expected,
                "H1-D23 expected " + expected + " on release: " + end);
    }

    private static boolean isLockedBlock(TargetDescriptor descriptor, BlockPos target) {
        return CROSSHAIR.equals(descriptor.target()) && target.equals(descriptor.position());
    }

    private static void aim(StandEntity stand, BlockPos target) {
        Vec3 eye = Vec3.atCenterOf(target).add(-0.5 - 1.7 - stand.getBbWidth() / 2, -0.3, 0);
        stand.setPos(eye.subtract(0, stand.getEyeHeight(), 0));
        stand.setXRot(0);
        stand.setYRot(-90);
        stand.setYHeadRot(-90);
    }

    private static void dispatch(TwohMockPlayer player, CustomPacketPayload payload) {
        NetworkRegistry.handleModdedPayload(player.connection, new ServerboundCustomPayloadPacket(payload));
    }

    private static <T extends CustomPacketPayload> T last(List<CustomPacketPayload> payloads, Class<T> type) {
        return payloads.reversed().stream().filter(type::isInstance).map(type::cast).findFirst().orElse(null);
    }

    private static final class Scene implements GameTestListener {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final BlockPos target;
        private final AABB bounds;
        private final BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        private final BlockState original;
        private final CompoundTag originalBlockEntity;
        private final List<Entity> existing;

        private Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            target = helper.absolutePos(BlockPos.ZERO).offset(7, 12, 0);
            bounds = new AABB(target).inflate(2);
            original = level.getBlockState(target);
            var blockEntity = level.getBlockEntity(target);
            originalBlockEntity = blockEntity == null ? null : blockEntity.saveWithFullMetadata(level.registryAccess());
            existing = nearby();
            helper.testInfo.addListener(this);
        }

        private List<Entity> nearby() {
            return level.getEntitiesOfClass(Entity.class, bounds,
                    entity -> entity.getType() == EntityType.PIG || entity instanceof ItemEntity);
        }

        private List<Entity> outputs() {
            return nearby().stream().filter(entity -> !existing.contains(entity)).toList();
        }

        private void assertUnchanged(TwohMockPlayer player, String when) {
            helper.assertTrue(level.getBlockState(target) == grass && outputs().isEmpty(),
                    "H1-D23 " + when + " changed the original grass block or left an output");
            helper.assertValueEqual(TwohSoulEnergy.get(player), SOULS, "H1-D23 soul balance after " + when);
        }

        private void close() {
            outputs().forEach(Entity::discard);
            SilentBlocks.set(level, target, original);
            if (originalBlockEntity != null) {
                SilentBlocks.loadBlockEntity(level, target, originalBlockEntity);
            }
        }

        @Override public void testStructureLoaded(GameTestInfo test) {}
        @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
        @Override public void testAddedForRerun(GameTestInfo test, GameTestInfo rerun, GameTestRunner runner) {}
    }
}
