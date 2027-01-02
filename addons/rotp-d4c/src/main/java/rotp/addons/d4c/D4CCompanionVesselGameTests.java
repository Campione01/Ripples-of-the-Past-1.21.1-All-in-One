package rotp.addons.d4c;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import rotp.addons.d4c.D4CCorpseRegistry.HolderKind;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.addons.d4c.ability.D4CPhase2BAbility.Mode;
import rotp.addons.d4c.api.D4CLoveTrainVessel;
import rotp.addons.d4c.api.D4CLoveTrainVessel.Reason;
import rotp.addons.d4c.network.AllowCompanionVesselPayload;
import rotp.addons.d4c.network.OpenCompanionCorpsePayload;
import rotp.addons.d4c.network.OpenCorpsePanelRequestPayload;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

import io.netty.buffer.Unpooled;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** As in the manga suite, Star Platinum stands in for Ticket to Ride in D4C's own server. */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CCompanionVesselGameTests {
    private static final ResourceLocation TICKET = ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");
    private static final int TIMEOUT = GameTestChunkTickets.WAIT_TICKS + 20;
    private static final Vec3 ORIGIN = new Vec3(1.5, 2, 1.5);

    private D4CCompanionVesselGameTests() {}

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_companion_body")
    public static void loveTrainLeavesEveryOriginalInTheWolf(GameTestHelper helper) {
        run(helper, false, scene -> {
            giveStand(helper, scene.pet, TICKET);
            Map<Item, UUID> tokens = scene.absorbParts(false);
            scene.start();
            scene.checkTether();
            helper.assertTrue(!D4CCompanions.extract(scene.owner, scene.pet, D4CAddon.SAINT_CORPSE_EARS.get()),
                    "The owner could extract a part while the wolf served Love Train");
            scene.assertBody(tokens);
            helper.assertTrue(D4CLoveTrainManga.tracked(scene.pet)
                            && D4CLoveTrainVessel.servingUser(scene.pet).filter(scene.owner.getUUID()::equals).isPresent()
                            && scene.pet.getUUID().equals(D4CLoveTrainManga.vesselOf(scene.owner)),
                    "The wolf is not the tracked vessel of its owner");
            scene.stop();
            scene.assertReleased();
            scene.assertBody(tokens);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_companion_ticket")
    public static void aCompleteCompanionStillNeedsTicketToRide(GameTestHelper helper) {
        run(helper, false, scene -> {
            // Pin a different Stand so absorption cannot randomly awaken the stand-in.
            giveStand(helper, scene.pet, ResourceLocation.fromNamespaceAndPath("jojo_ripples", "the_world"));
            Map<Item, UUID> tokens = scene.absorbParts(false);
            helper.assertTrue(D4CCorpseLoan.canLend(scene.pet)
                            && D4CLoveTrainVessel.canServe(scene.pet, scene.owner).reason() == Reason.NO_TICKET_TO_RIDE
                            && !D4CPhase2BService.execute(Mode.LOVE_TRAIN, helper.getLevel(), scene.owner),
                    "A companion with every part bypassed Ticket to Ride");
            scene.assertReleased();
            scene.assertBody(tokens);
        });
    }

    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_companion_recall")
    public static void recallingOneAbsorbedPartEndsTheCompanionsLoveTrain(GameTestHelper helper) {
        run(helper, false, scene -> {
            giveStand(helper, scene.pet, TICKET);
            Map<Item, UUID> tokens = scene.absorbParts(true);
            scene.start();
            Item ears = D4CAddon.SAINT_CORPSE_EARS.get();
            UUID token = tokens.remove(ears);
            helper.assertTrue(scene.registry.returnToSource(scene.owner.server, token, scene.trial),
                    "The spring could not recall the original ears");
            scene.checkTether();
            scene.assertReleased();
            scene.assertBody(tokens);
            helper.assertTrue(scene.registry.instance(ears, token).state() == State.SPRING
                            && D4CLoveTrainVessel.canServe(scene.pet, scene.owner).reason() == Reason.NO_COMPLETE_CORPSE,
                    "The wolf could still supply a complete corpse after the recall");
        });
    }

    // a companion that needs no permission shows none, and asking for one changes nothing
    @GameTest(template = "empty", timeoutTicks = TIMEOUT, batch = "d4c_lt_companion_free")
    public static void aWolfsFigureAsksForNoPermission(GameTestHelper helper) {
        runWatched(helper, false, (scene, owner, other) -> {
            giveStand(helper, scene.pet, TICKET);
            send(owner, new OpenCorpsePanelRequestPayload(scene.pet.getId()));
            helper.assertTrue(shown(owner).isEmpty(), "A wolf's figure asked for a permission it does not need");
            send(owner, new AllowCompanionVesselPayload(scene.pet.getUUID(), true));
            helper.assertTrue(!D4CLoveTrainVessel.isAllowed(scene.pet)
                            && D4CLoveTrainVessel.canServe(scene.pet, scene.owner).reason() == Reason.NO_COMPLETE_CORPSE,
                    "A permission was saved with the wolf");
        });
    }

    @GameTestGenerator
    public static Collection<TestFunction> maidVesselTests() {
        if (!D4CMaidBaubleGameTests.loaded()) return List.of();
        return List.of(new TestFunction("d4c_lt_companion_pack",
                "d4ccompanionvesselgametests.lovetrainreturnstheoriginalmaidinventorystack", D4CAddon.MOD_ID + ":empty",
                Rotation.NONE, TIMEOUT, 0L, true, D4CCompanionVesselGameTests::loveTrainReturnsTheOriginalMaidInventoryStack),
                new TestFunction("d4c_lt_maid_body", "d4ccompanionvesselgametests.maidabsorbscompletecorpseforlovetrain",
                        D4CAddon.MOD_ID + ":empty", Rotation.NONE, TIMEOUT, 0L, true,
                        D4CCompanionVesselGameTests::maidAbsorbsCompleteCorpseForLoveTrain),
                new TestFunction("d4c_lt_maid_owner", "d4ccompanionvesselgametests.onlyherownerallowsthemaidonherfigure",
                        D4CAddon.MOD_ID + ":empty", Rotation.NONE, TIMEOUT, 0L, true,
                        D4CCompanionVesselGameTests::onlyHerOwnerAllowsTheMaidOnHerFigure),
                new TestFunction("d4c_lt_maid_needs", "d4ccompanionvesselgametests.theallowedmaidstillneedsticketandcorpse",
                        D4CAddon.MOD_ID + ":empty", Rotation.NONE, TIMEOUT, 0L, true,
                        D4CCompanionVesselGameTests::theAllowedMaidStillNeedsTicketAndCorpse));
    }

    private static void onlyHerOwnerAllowsTheMaidOnHerFigure(GameTestHelper helper) {
        runWatched(helper, true, (scene, owner, other) -> {
            giveStand(helper, scene.pet, TICKET);
            giveStand(helper, other.player, D4CAddon.D4C.getId());
            var allow = new AllowCompanionVesselPayload(scene.pet.getUUID(), true);
            var forbid = new AllowCompanionVesselPayload(scene.pet.getUUID(), false);
            send(owner, new OpenCorpsePanelRequestPayload(scene.pet.getId()));
            helper.assertTrue(shown(owner).equals(Optional.of(false)),
                    "Her figure does not show that she may not serve yet: " + shown(owner));
            send(other, allow);
            Vec3 near = scene.pet.position();
            scene.pet.setPos(scene.owner.position().add(4.1, 0, 0));
            send(owner, allow);
            scene.pet.setPos(near);
            helper.assertTrue(!D4CLoveTrainVessel.isAllowed(scene.pet) && other.payloads(OpenCompanionCorpsePayload.class).isEmpty(),
                    "Another player, or her owner from beyond four blocks, allowed the maid");
            assertRefused(helper, other.player, D4CLoveTrainManga.MSG_VESSEL_OWNED_BY_ANOTHER);
            assertRefused(helper, scene.owner, D4CLoveTrainManga.MSG_VESSEL_NOT_ALLOWED);
            send(owner, allow);
            helper.assertTrue(D4CLoveTrainVessel.isAllowed(scene.pet) && shown(owner).equals(Optional.of(true)),
                    "Her owner could not allow the maid on her figure: " + shown(owner));
            send(other, forbid);
            helper.assertTrue(D4CLoveTrainVessel.isAllowed(scene.pet), "Another player withdrew the owner's permission");
            assertRefused(helper, other.player, D4CLoveTrainManga.MSG_VESSEL_OWNED_BY_ANOTHER);
            send(owner, forbid);
            helper.assertTrue(!D4CLoveTrainVessel.isAllowed(scene.pet) && shown(owner).equals(Optional.of(false)),
                    "Her owner could not withdraw the permission on her figure: " + shown(owner));
            assertRefused(helper, scene.owner, D4CLoveTrainManga.MSG_VESSEL_NOT_ALLOWED);
        });
    }

    private static void theAllowedMaidStillNeedsTicketAndCorpse(GameTestHelper helper) {
        runWatched(helper, true, (scene, owner, other) -> {
            send(owner, new AllowCompanionVesselPayload(scene.pet.getUUID(), true));
            helper.assertTrue(D4CLoveTrainVessel.isAllowed(scene.pet), "Her owner could not allow the maid");
            assertRefused(helper, scene.owner, D4CLoveTrainManga.MSG_NEEDS_VESSEL);
            giveStand(helper, scene.pet, TICKET);
            assertRefused(helper, scene.owner, D4CLoveTrainManga.MSG_VESSEL_NO_CORPSE);
            Map<Item, UUID> tokens = scene.absorbParts(false);
            scene.start();
            scene.checkTether();
            send(owner, new AllowCompanionVesselPayload(scene.pet.getUUID(), false));
            helper.assertTrue(D4CLoveTrainVessel.isCarrying(scene.pet), "Her figure ended a running Love Train");
            scene.stop();
            scene.assertReleased();
            scene.assertBody(tokens);
            send(owner, new AllowCompanionVesselPayload(scene.pet.getUUID(), false));
            assertRefused(helper, scene.owner, D4CLoveTrainManga.MSG_VESSEL_NOT_ALLOWED);
        });
    }

    private static void assertRefused(GameTestHelper helper, ServerPlayer user, String reason) {
        helper.assertTrue(!D4CPhase2BService.execute(Mode.LOVE_TRAIN, helper.getLevel(), user),
                "Love Train started, expected " + reason);
        String said = D4CPhase2BService.refusalKey(Mode.LOVE_TRAIN, user);
        helper.assertTrue(reason.equals(said), "Love Train is refused with " + said + ", expected " + reason);
    }

    private static void send(D4CRecordingServerPlayer from, CustomPacketPayload request) {
        NetworkRegistry.handleModdedPayload(from.player.connection, new ServerboundCustomPayloadPacket(request));
    }

    /** The permission on the last figure the player got, as their client reads the packet. */
    private static Optional<Boolean> shown(D4CRecordingServerPlayer viewer) {
        var data = new RegistryFriendlyByteBuf(Unpooled.buffer(), viewer.player.registryAccess());
        OpenCompanionCorpsePayload.STREAM_CODEC.encode(data, viewer.payloads(OpenCompanionCorpsePayload.class).getLast());
        return OpenCompanionCorpsePayload.STREAM_CODEC.decode(data).vesselAllowed();
    }

    private static void maidAbsorbsCompleteCorpseForLoveTrain(GameTestHelper helper) {
        run(helper, true, scene -> {
            giveStand(helper, scene.pet, TICKET);
            Map<Item, UUID> tokens = new LinkedHashMap<>();
            for (var part : D4CSaintCorpse.parts()) {
                var stack = new ItemStack(part);
                helper.assertTrue(scene.registry.allocateFromExternal(stack, scene.owner), "Could not issue " + part);
                tokens.put(part, stack.get(D4CSaintCorpse.TOKEN.get()));
                scene.owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
                D4CMaidBaubleGameTests.click(scene.owner, scene.pet);
                helper.assertTrue(scene.owner.getMainHandItem().isEmpty(), "The maid did not take " + part);
            }
            helper.assertTrue(D4CSaintCorpse.absorbedAll(scene.pet)
                            && D4CLoveTrainVessel.canServe(scene.pet, scene.owner).reason() == Reason.NOT_ALLOWED,
                    "A real maid must absorb every part and still require permission");
            scene.assertBody(tokens);
            helper.assertTrue(D4CCompanions.setVesselAllowed(scene.owner, scene.pet, true), "Cannot permit the maid");
            scene.start();
            scene.checkTether();
            var eye = D4CAddon.SAINT_CORPSE_LEFT_EYE.get();
            helper.assertFalse(D4CCompanions.extract(scene.owner, scene.pet, eye), "A serving maid gave up her eye");
            scene.assertBody(tokens);
            scene.stop();
            scene.assertReleased();
            helper.assertTrue(D4CCompanions.extract(scene.owner, scene.pet, eye)
                            && tokens.remove(eye).equals(scene.owner.getMainHandItem().get(D4CSaintCorpse.TOKEN.get()))
                            && !D4CCorpseLoan.canLend(scene.pet),
                    "Only the selected original should leave the maid's body");
            scene.assertBody(tokens);
        });
    }

    private static void loveTrainReturnsTheOriginalMaidInventoryStack(GameTestHelper helper) {
        run(helper, true, scene -> {
            giveStand(helper, scene.pet, TICKET);
            var pack = D4CMaidBaubles.storage(scene.pet).getFirst();
            int index = pack.getSlots() - 1;
            // All but the heart are in her body, the heart is in her bag.
            Item heart = D4CAddon.SAINT_CORPSE_HEART.get();
            Map<Item, UUID> body = scene.absorbParts(false);
            UUID token = body.remove(heart);
            helper.assertTrue(D4CCompanions.extract(scene.owner, scene.pet, heart), "Could not take the heart out of the maid");
            ItemStack corpse = scene.owner.getMainHandItem().copyAndClear();
            Component name = Component.literal("Maid's relic");
            corpse.set(DataComponents.CUSTOM_NAME, name);
            helper.assertTrue(!D4CCorpseLoan.canLend(scene.pet), "The maid lent a corpse without its heart");
            helper.assertTrue(pack.insertItem(index, corpse, false).isEmpty(), "The maid rejected the heart");
            D4CCompanions.scan(scene.pet);
            helper.assertTrue(D4CLoveTrainVessel.canServe(scene.pet, scene.owner).reason() == Reason.NOT_ALLOWED,
                    "A complete corpse bypassed the maid's permission");
            var stranger = D4CCorpseTestPlayers.silent(helper, "OtherOwner", ORIGIN.add(0, 0, 1));
            giveStand(helper, stranger, D4CAddon.D4C.getId());
            helper.assertTrue(!D4CCompanions.setVesselAllowed(stranger, scene.pet, true)
                            && !D4CLoveTrainVessel.isAllowed(scene.pet)
                            && D4CLoveTrainVessel.canServe(scene.pet, scene.owner).reason() == Reason.NOT_ALLOWED,
                    "A different D4C user could authorize the maid");
            helper.assertTrue(D4CCompanions.setVesselAllowed(scene.owner, scene.pet, true),
                    "Maid owner could not authorize her");
            scene.start();
            helper.assertTrue(pack.getStackInSlot(index).isEmpty()
                            && scene.registry.entry(heart).state() == State.LOVE_TRAIN,
                    "The original did not leave the maid's pack for Love Train");
            scene.assertBody(body);
            scene.checkTether();
            scene.stop();
            scene.assertReleased();
            ItemStack returned = pack.getStackInSlot(index);
            helper.assertTrue(token != null && token.equals(returned.get(D4CSaintCorpse.TOKEN.get()))
                            && name.equals(returned.get(DataComponents.CUSTOM_NAME)) && scene.registry.activeStack(returned)
                            && scene.registry.entry(heart).holderKind() == HolderKind.NPC
                            && scene.pet.getUUID().equals(scene.registry.entry(heart).holder()),
                    "The original, its components or its custody did not return to the same slot");
            scene.assertBody(body);
            scene.start();
            helper.assertTrue(pack.insertItem(index, new ItemStack(Items.APPLE), false).isEmpty(),
                    "Could not occupy the freed inventory slot");
            scene.stop();
            scene.assertReleased();
            var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, scene.pet.getBoundingBox().inflate(2),
                    drop -> token.equals(drop.getItem().get(D4CSaintCorpse.TOKEN.get())));
            // as with every vessel whose place is taken: it goes to another place of hers, nothing falls
            helper.assertTrue(pack.getStackInSlot(index).is(Items.APPLE) && drops.isEmpty()
                            && token.equals(scene.registry.entry(heart).token())
                            && D4CNpcCustody.carries(scene.pet, token, ItemStack.EMPTY)
                            && D4CNpcCustody.countParts(scene.pet) == D4CSaintCorpse.parts().size(),
                    "An occupied slot must retain its item and the maid every part");
            scene.assertBody(body);
        });
    }

    private static void run(GameTestHelper helper, boolean maid, Consumer<Scene> test) {
        whenLoaded(helper, registry -> play(helper, registry,
                D4CCorpseTestPlayers.silent(helper, "CompanionOwner", ORIGIN), maid, test));
    }

    private interface WatchedTest {
        void run(Scene scene, D4CRecordingServerPlayer owner, D4CRecordingServerPlayer other);
    }

    /** With what the owner's client is sent, and another player beside them. */
    private static void runWatched(GameTestHelper helper, boolean maid, WatchedTest test) {
        whenLoaded(helper, registry -> {
            try (var owner = new D4CRecordingServerPlayer(helper, "VesselOwner", helper.absoluteVec(ORIGIN));
                    var other = new D4CRecordingServerPlayer(helper, "VesselGuest", helper.absoluteVec(ORIGIN.add(0, 0, 1)))) {
                play(helper, registry, owner.player, maid, scene -> test.run(scene, owner, other));
            }
        });
    }

    private static void whenLoaded(GameTestHelper helper, Consumer<D4CCorpseRegistry> test) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, () -> {
            D4CCorpseUniquenessGameTests.enforced(helper, test::accept);
            helper.succeed();
        });
    }

    private static void play(GameTestHelper helper, D4CCorpseRegistry registry, ServerPlayer owner, boolean maid,
            Consumer<Scene> test) {
        giveStand(helper, owner, D4CAddon.D4C.getId());
        TamableAnimal pet = maid ? D4CMaidBaubleGameTests.maid(helper, owner, ORIGIN.add(2, 0, 0))
                : wolf(helper, owner);
        boolean loadedBefore = D4CLoveTrainManga.testTicketToRideLoaded;
        var standBefore = D4CLoveTrainManga.testVesselStand;
        D4CLoveTrainManga.testTicketToRideLoaded = true;
        D4CLoveTrainManga.testVesselStand = TICKET;
        try {
            test.accept(new Scene(helper, owner, pet, registry, UUID.randomUUID()));
        }
        finally {
            D4CLoveTrainManga.testTicketToRideLoaded = loadedBefore;
            D4CLoveTrainManga.testVesselStand = standBefore;
            if (owner.hasEffect(D4CAddon.LOVE_TRAIN)) D4CPhase2BService.deactivateLoveTrain(owner);
            pet.discard();
        }
    }

    private static TamableAnimal wolf(GameTestHelper helper, ServerPlayer owner) {
        var wolf = EntityType.WOLF.create(helper.getLevel());
        helper.assertTrue(wolf != null, "Could not create the wolf");
        wolf.moveTo(owner.getX() + 2, owner.getY(), owner.getZ(), 0, 0);
        wolf.setNoAi(true);
        wolf.tame(owner);
        helper.assertTrue(helper.getLevel().addFreshEntity(wolf), "Could not add the wolf");
        return wolf;
    }

    private static void giveStand(GameTestHelper helper, LivingEntity living, ResourceLocation stand) {
        PowerClass.STAND.attachPower(living);
        helper.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.get(living),
                StandInstance.fromExistingStandId(stand)).applied(), "Could not give " + stand);
    }

    private record Scene(GameTestHelper helper, ServerPlayer owner, TamableAnimal pet, D4CCorpseRegistry registry,
            UUID trial) {
        Map<Item, UUID> absorbParts(boolean springEars) {
            Map<Item, UUID> originals = new LinkedHashMap<>();
            owner.setShiftKeyDown(true);
            for (Item part : D4CSaintCorpse.parts()) {
                if (springEars && part == D4CAddon.SAINT_CORPSE_EARS.get()) {
                    var source = GlobalPos.of(owner.level().dimension(), owner.blockPosition());
                    helper.assertTrue(registry.issueAtSpring(source, part, owner, trial) != null, "No spring award");
                }
                else {
                    ItemStack stack = new ItemStack(part);
                    helper.assertTrue(registry.allocateFromExternal(stack, owner), "Could not issue " + part);
                    owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
                }
                ItemStack held = owner.getMainHandItem();
                helper.assertTrue(held.is(part) && registry.mayUseStack(owner, held), "No original in hand for " + part);
                originals.put(part, held.get(D4CSaintCorpse.TOKEN.get()));
                helper.assertTrue(D4CCompanions.absorb(owner, pet, held) && owner.getMainHandItem().isEmpty(),
                        "The wolf could not absorb " + part);
            }
            owner.setShiftKeyDown(false);
            helper.assertTrue(originals.size() == D4CSaintCorpse.parts().size() && D4CSaintCorpse.absorbedAll(pet), "Missing absorbed parts");
            return originals;
        }

        void assertBody(Map<Item, UUID> originals) {
            helper.assertTrue(D4CSaintCorpse.absorbed(pet).size() == originals.size(), "The companion's body changed size");
            originals.forEach((part, token) -> {
                var entry = registry.body(part, pet.getUUID());
                helper.assertTrue(entry != null && entry.state() == State.ABSORBED && entry.holderKind() == HolderKind.NPC
                                && token.equals(entry.token()) && D4CSaintCorpse.hasAbsorbed(pet, part),
                        "The original left the companion's body: " + part);
            });
        }

        void start() {
            helper.assertTrue(owner.getInventory().isEmpty() && D4CLoveTrainVessel.canServe(pet, owner).ok()
                            && D4CPhase2BService.execute(Mode.LOVE_TRAIN, helper.getLevel(), owner)
                            && D4CLoveTrainVessel.isCarrying(pet) && D4CPhase2BService.ownsLoveTrainCorpse(owner)
                            && pet.getUUID().equals(owner.getPersistentData().getUUID(D4CCorpseLoan.LENDER)),
                    "Love Train did not start with only the companion's corpse");
        }

        void checkTether() {
            int interval = D4CLoveTrainManga.USER_CHECK_TICKS;
            owner.tickCount += interval - owner.tickCount % interval;
            D4CLoveTrainManga.tickUser(owner);
        }

        void stop() {
            helper.assertTrue(D4CPhase2BService.execute(Mode.LOVE_TRAIN_DEACTIVATE, helper.getLevel(), owner),
                    "The owner could not stop Love Train");
        }

        void assertReleased() {
            helper.assertTrue(!owner.hasEffect(D4CAddon.LOVE_TRAIN) && !D4CPhase2BService.ownsLoveTrainCorpse(owner)
                            && !pet.getPersistentData().hasUUID(D4CLoveTrainManga.SERVING)
                            && D4CLoveTrainManga.vesselOf(owner) == null && owner.getInventory().isEmpty()
                            && D4CCorpseLoan.KEYS.stream().noneMatch(owner.getPersistentData()::contains),
                    "The owner retained the companion's corpse or the vessel link");
        }
    }
}
