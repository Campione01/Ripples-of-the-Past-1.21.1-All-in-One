package rotp.addons.twoh;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.twoh.overwrite.CorpseInterventions;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.powersystem.PowerClass;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpseInterventionGameTests {
    private static final ResourceLocation SIGHT = TheWorldOverHeavenAddon.id("corpse_visibility");
    private static final ResourceLocation PULL = TheWorldOverHeavenAddon.id("corpse_resonance_pull");
    private static final ResourceLocation REARRANGE = TheWorldOverHeavenAddon.id("corpse_rearrangement");
    private static final String BATCH = "twohCorpseInterventions";

    private TwohCorpseInterventionGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseWritesRefuseForeignPlayersBeforeQuoting(GameTestHelper helper) {
        var writer = new TwohMockPlayer(helper);
        var foreign = new TwohMockPlayer(helper);
        var operations = List.of(SIGHT, PULL, REARRANGE, TheWorldOverHeavenAddon.id("corpse_passive_suppression"),
                TheWorldOverHeavenAddon.id("corpse_force_unslot"), TheWorldOverHeavenAddon.id("corpse_erosion_handover"));
        for (ResourceLocation operation : operations) {
            var quote = CorpseInterventions.quote(writer, foreign, operation, "");
            helper.assertTrue(quote.code() == Code.WRONG_TARGET && quote.cost() == 0,
                    "Foreign-player write received a quote for " + operation);
            helper.assertFalse(CorpseInterventions.visible(operation, foreign, false),
                    "Foreign-player row shows " + operation);
            helper.assertFalse(CorpseInterventions.apply(writer, foreign, operation, "", 0),
                    "Foreign-player corpse write applied " + operation);
        }
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.assertValueEqual(CorpseInterventions.quote(writer, writer, SIGHT, "").code(), Code.DISABLED,
                    "Corpse Sight enabled without D4C");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseSightOnlyShowsRealDropsToItsWriter(GameTestHelper helper) throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        var writerPackets = new ArrayList<ClientboundLevelParticlesPacket>();
        var observerPackets = new ArrayList<ClientboundLevelParticlesPacket>();
        var writer = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundLevelParticlesPacket particles) writerPackets.add(particles);
        });
        var observer = new TwohMockPlayer(helper, packet -> {
            if (packet instanceof ClientboundLevelParticlesPacket particles) observerPackets.add(particles);
        });
        PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
        var level = helper.getLevel();
        level.players().add(observer);
        try (IssuedCorpse fixture = new IssuedCorpse(writer)) {
            var genuine = fixture.drop(helper, fixture.part(helper, CorpsePower.RIGHT_EYE), new Vec3(8, 3, 0));
            var copied = fixture.drop(helper, genuine.getItem().copy(), new Vec3(8, 3, 2));
            copied.setItem(genuine.getItem().copy());
            helper.assertTrue(CorpseInterventions.apply(writer, writer, SIGHT, "", 15), "Corpse Sight did not apply");
            var record = written(helper, writer, SIGHT, "");
            helper.assertValueEqual(record.expiresGameTime() - record.createdGameTime(), 1200L, "Corpse Sight duration");
            writer.tickCount = 10;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(writer));
            var cues = writerPackets.stream().filter(packet -> packet.getParticle() instanceof DustParticleOptions).toList();
            helper.assertTrue(cues.stream().anyMatch(packet -> packet.getX() == genuine.getX())
                    && cues.stream().noneMatch(packet -> packet.getZ() == copied.getZ()), "Corpse Sight did not isolate the genuine drop");
            helper.assertTrue(observerPackets.stream().noneMatch(packet -> packet.getParticle() instanceof DustParticleOptions),
                    "Another player got the private sight cue");
            helper.assertFalse(genuine.isCurrentlyGlowing(), "Corpse Sight changed the shared glow flag");
            helper.assertTrue(OverwriteStates.restore(writer, record.id()), "Could not revert Corpse Sight from the ledger");
            writerPackets.clear();
            writer.tickCount = 20;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(writer));
            helper.assertTrue(writerPackets.stream().noneMatch(packet -> packet.getParticle() instanceof DustParticleOptions),
                    "Corpse Sight continued after restore");
        } finally {
            level.players().remove(observer);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void resonanceRestoresExactLoosePartWithoutResettingCooldown(GameTestHelper helper)
            throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        var writer = new TwohMockPlayer(helper);
        PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
        try (IssuedCorpse fixture = new IssuedCorpse(writer)) {
            List<ResourceLocation> required = List.of(CorpsePower.RIGHT_EYE, CorpsePower.LEFT_EYE, CorpsePower.PART_IDS.get(0),
                    CorpsePower.PART_IDS.get(2), CorpsePower.PART_IDS.get(3), CorpsePower.PART_IDS.get(4),
                    CorpsePower.PART_IDS.get(5));
            fixture.carry(helper, required);
            var piece = fixture.part(helper, CorpsePower.PART_IDS.get(8));
            var drop = fixture.drop(helper, piece, new Vec3(8, 3, 0));
            var picked = fixture.drop(helper, fixture.part(helper, CorpsePower.PART_IDS.get(7)), new Vec3(8, 3, 2));
            UUID pickedToken = corpseToken(picked.getItem());
            var eye = writer.getInventory().getItem(0);
            writer.getInventory().setItem(0, ItemStack.EMPTY);
            helper.assertValueEqual(CorpseInterventions.quote(writer, writer, PULL, "").code(), Code.CORPSE_PART_REQUIRED,
                    "Resonance used the previous scan's Right Eye");
            writer.getInventory().setItem(0, eye);
            Vec3 anchor = drop.position();
            Vec3 initial = new Vec3(0.1, 0.2, -0.1);
            drop.setDeltaMovement(initial);
            UUID token = corpseToken(drop.getItem());
            helper.assertTrue(CorpseInterventions.apply(writer, writer, PULL, "", 60), "Corpse Resonance did not apply");
            var record = written(helper, writer, PULL, "");
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(writer));
            helper.assertTrue(drop.getDeltaMovement().dot(writer.position().subtract(anchor)) > 0
                    && !drop.getDeltaMovement().equals(initial), "Resonance did not pull the part");
            drop.setPos(anchor.add(-2, 0, 0));
            var recipient = new TwohMockPlayer(helper);
            recipient.setPos(picked.position());
            picked.setNoPickUpDelay();
            picked.playerTouch(recipient);
            helper.assertTrue(picked.isRemoved() && recipient.getInventory().items.stream()
                    .anyMatch(stack -> pickedToken.equals(corpseToken(stack))), "The witnessed pickup did not occur");
            IssuedCorpse.invoke(fixture.reconcile, recipient);
            helper.assertTrue(OverwriteStates.restore(writer, record.id()), "The same loose corpse could not be restored");
            helper.assertValueEqual(drop.position(), anchor, "Resonance did not restore the anchor");
            helper.assertValueEqual(drop.getDeltaMovement(), initial, "Resonance did not restore velocity");
            helper.assertValueEqual(corpseToken(drop.getItem()), token, "Resonance changed the part token");
            helper.assertTrue(picked.isRemoved() && recipient.getInventory().items.stream()
                    .anyMatch(stack -> pickedToken.equals(corpseToken(stack))), "Resonance undid a later pickup");
            recipient.getInventory().clearContent();
            helper.assertValueEqual(CorpseInterventions.quote(writer, writer, PULL, "").code(), Code.ALREADY_EXISTS,
                    "Reverting Resonance cleared its cooldown");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void rearrangementRefusesToOverwriteChangedOwnSlot(GameTestHelper helper) throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        try (var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
                var fixture = new IssuedCorpse(online.player)) {
            var writer = online.player;
            PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
            fixture.carry(helper, CorpsePower.PART_IDS);
            var inventory = writer.getInventory();
            var inscription = Component.literal("Original inscription");
            inventory.getItem(0).set(DataComponents.CUSTOM_NAME, inscription);
            UUID first = corpseToken(inventory.getItem(0));
            UUID second = corpseToken(inventory.getItem(1));
            String firstOption = CorpsePower.PART_IDS.get(0).toString();
            String secondOption = CorpsePower.PART_IDS.get(1).toString();
            helper.assertTrue(CorpseInterventions.apply(writer, writer, REARRANGE, firstOption, 50),
                    "The writer's own body slot refused to absorb the genuine part");
            helper.assertTrue(CorpseInterventions.apply(writer, writer, REARRANGE, secondOption, 50),
                    "A second independent body slot refused its part");
            var firstRecord = written(helper, writer, REARRANGE, firstOption);
            var secondRecord = written(helper, writer, REARRANGE, secondOption);
            helper.assertTrue(inventory.getItem(0).isEmpty() && inventory.getItem(1).isEmpty()
                    && CorpsePower.absorbedParts(writer) == 2, "Rearrangement did not absorb both selected originals");
            inventory.setItem(0, new ItemStack(Items.DIRT));
            helper.assertFalse(OverwriteStates.restore(writer, firstRecord.id()), "Restore overwrote an occupied slot");
            helper.assertTrue(inventory.getItem(0).is(Items.DIRT) && CorpsePower.absorbedParts(writer) == 2,
                    "A refused restore changed inventory or absorbed parts");
            inventory.setItem(0, ItemStack.EMPTY);
            helper.assertTrue(OverwriteStates.restore(writer, firstRecord.id()) && OverwriteStates.restore(writer, secondRecord.id()),
                    "Could not restore both legal slots");
            helper.assertValueEqual(corpseToken(inventory.getItem(0)), first, "First restored UUID");
            helper.assertValueEqual(inventory.getItem(0).get(DataComponents.CUSTOM_NAME), inscription, "Restored inscription");
            helper.assertValueEqual(corpseToken(inventory.getItem(1)), second, "Second restored UUID");
            helper.assertValueEqual(CorpsePower.absorbedParts(writer), 0, "Restored parts still counted as absorbed");
        }
        helper.succeed();
    }

    private static OverwriteStates.StateRecord written(GameTestHelper helper, ServerPlayer writer, ResourceLocation id,
            String option) {
        var state = OverwriteStates.records(writer).stream().filter(row -> row.operation().equals(id)
                && row.option().equals(option)).findFirst().orElse(null);
        helper.assertTrue(state != null && state.corpseData() != null && writer.getUUID().equals(state.author()),
                "The ordinary authored state did not bind the corpse write");
        return state;
    }

    private static UUID corpseToken(ItemStack stack) {
        var key = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "corpse_token");
        var component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(key);
        return component != null && stack.get(component) instanceof UUID id ? id : null;
    }

    /** Uses D4C's GameTest fixture switch and releases only the exact IDs this test issued. */
    private static final class IssuedCorpse implements AutoCloseable {
        private final ServerPlayer player;
        private final Object registry;
        private final boolean oldEnforcement;
        private final MethodHandle setEnforcement;
        private final MethodHandle allocate;
        private final MethodHandle reconcile;
        private final List<ItemStack> issued = new ArrayList<>();
        private final List<ItemEntity> drops = new ArrayList<>();

        private IssuedCorpse(ServerPlayer player) throws ReflectiveOperationException {
            this.player = player;
            var type = Class.forName("rotp.addons.d4c.D4CCorpseRegistry");
            var events = Class.forName("rotp.addons.d4c.D4CCorpseEvents");
            registry = type.getMethod("get", MinecraftServer.class).invoke(null, player.server);
            oldEnforcement = (boolean) type.getMethod("enforced", MinecraftServer.class).invoke(null, player.server);
            var methods = MethodHandles.publicLookup();
            setEnforcement = MethodHandles.privateLookupIn(type, MethodHandles.lookup())
                    .findStatic(type, "setTestEnforcement", MethodType.methodType(void.class, boolean.class));
            allocate = methods.findVirtual(type, "allocateFromExternal",
                    MethodType.methodType(boolean.class, ItemStack.class, ServerPlayer.class));
            reconcile = methods.findStatic(events, "reconcileGivenCorpse",
                    MethodType.methodType(void.class, ServerPlayer.class));
            invoke(setEnforcement, true);
        }

        private ItemStack part(GameTestHelper helper, ResourceLocation id) throws ReflectiveOperationException {
            ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(id));
            helper.assertTrue((boolean) invoke(allocate, registry, stack, player) && corpseToken(stack) != null,
                    "Could not issue test original " + id);
            issued.add(stack.copy());
            return stack;
        }

        private void carry(GameTestHelper helper, List<ResourceLocation> parts) throws ReflectiveOperationException {
            for (ResourceLocation id : parts) {
                player.getInventory().setItem(player.getInventory().getFreeSlot(), part(helper, id));
            }
            invoke(reconcile, player);
        }

        private ItemEntity drop(GameTestHelper helper, ItemStack stack, Vec3 offset) {
            Vec3 at = player.position().add(offset);
            var drop = new ItemEntity(player.level(), at.x, at.y, at.z, stack);
            drop.setNoGravity(true);
            drop.setNeverPickUp();
            helper.assertTrue(helper.getLevel().addFreshEntity(drop), "Could not place the corpse drop witness");
            drops.add(drop);
            return drop;
        }

        @Override
        public void close() throws ReflectiveOperationException {
            try {
                drops.forEach(ItemEntity::discard);
                player.getInventory().clearContent();
                for (ItemStack original : issued) TwohD4CCorpseGameTests.releaseIssuedCorpse(player, original);
            } finally {
                invoke(setEnforcement, oldEnforcement);
            }
        }

        private static Object invoke(MethodHandle method, Object... arguments) {
            try {
                return method.invokeWithArguments(arguments);
            } catch (Throwable failure) {
                throw new IllegalStateException("D4C corpse fixture call failed", failure);
            }
        }
    }
}
