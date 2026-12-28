package rotp.addons.scarymonsters.gametest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.SyncAttachmentsPayload;
import rotp.addons.scarymonsters.ChoosePartPayload;
import rotp.addons.scarymonsters.DinosaurParts;
import rotp.addons.scarymonsters.DinosaurParts.Part;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.ScaryMonstersService;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.addons.scarymonsters.gametest.ScaryOwnerDeathGameTests.OnlinePlayer;
import rotp.addons.scarymonsters.kind.DinosaurKind.Body;
import rotp.addons.scarymonsters.kind.DinosaurKinds;
import rotp.core.api.entity.PlayerForms;
import rotp.core.api.entity.PlayerVessels;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.OverwriteProviders;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.TierView;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;
import rotp.core.api.stand.StandPowerTransitions;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandInstance;

@GameTestHolder("scary_monsters_owner_death")
@PrefixGameTestTemplate(false)
public final class ScaryMorphOverwriteGameTests {
    private static final ResourceLocation HANDLER = ScaryMonstersAddon.id("morph_parts");
    private static final ResourceLocation MORPH = ScaryMonstersAddon.id("sbr/morph_part");
    private static final ResourceLocation GROUND = ScaryMonstersAddon.id("sbr/ground_part");
    private static final int TIMEOUT = GameTestChunkTickets.WAIT_TICKS + 100;

    private ScaryMorphOverwriteGameTests() {}

    @GameTest(template = "empty", batch = "scary_part_form")
    public static void morphProviderRegistersBothOperationsAndAllChoices(GameTestHelper h) {
        var entry = OverwriteProviders.snapshot().find(HANDLER).orElseThrow();
        h.assertTrue(entry.owner().equals(ScaryMonstersAddon.MOD_ID) && entry.schemas().keySet().equals(Set.of(MORPH, GROUND)),
                "Missing or foreign morph registration");
        for (var schema : entry.schemas().values()) {
            boolean morph = schema.operationId().equals(MORPH);
            var options = morph ? Set.of("head_ground", "head_aquatic", "head_flying", "torso_ground", "torso_aquatic",
                    "torso_flying", "tail_ground", "tail_aquatic", "tail_flying") : Set.of("head", "torso", "tail");
            h.assertTrue(schema.kind() == OperationSchema.Kind.STATE && schema.receiptVersion() == 1
                    && schema.modes().keySet().equals(options), "Wrong operation schema: " + schema.operationId());
            for (String option : options) {
                var mode = schema.modes().get(option);
                var example = parameters(option);
                h.assertTrue(schema.accepts(SubjectRef.Kind.PLAYER, example)
                                && schema.accepts(SubjectRef.Kind.SELF, example) == morph
                                && !schema.accepts(SubjectRef.Kind.MOB, example)
                                && mode.intent() == (morph ? OperationSchema.Intent.BENEFICIAL : OperationSchema.Intent.HOSTILE)
                                && mode.selfAccess() == OperationSchema.SelfAccess.DIRECT
                                && mode.inputs().isEmpty() && mode.shapes().isEmpty() && mode.magnitude().isEmpty(),
                        "Wrong access or parameters: " + option);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "scary_part_form", timeoutTicks = TIMEOUT)
    public static void morphPartRequiresSelectedPlayerInNativeForm(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            try (Fixture f = new Fixture(h, "Morph")) {
                OnlinePlayer user = f.user;
                var self = request(user, user, MORPH, "head_aquatic");
                h.assertTrue(provider().plan(self) instanceof Refusal && PlayerForms.form(user).isEmpty(),
                        "A preview created a missing Dinosaur Form");
                f.start();
                var originalForm = PlayerForms.form(user).orElseThrow();
                var preset = user.getData(ScaryMonstersAddon.PARTS);
                var sent = watchParts(user);
                var plan = ready(h, self, 2400);
                h.assertTrue(!breathesUnderwater(h, user) && DinosaurParts.effective(user).equals(preset) && sent.isEmpty(),
                        "A preview granted a trait or sent a snapshot");
                var head = commit(h, self, plan, 2400);
                DinosaurParts aquatic = preset.with(Part.HEAD, Body.AQUATIC);
                h.assertTrue(breathesUnderwater(h, user) && DinosaurParts.effective(user).equals(aquatic)
                                && sent.equals(List.of(aquatic)) && user.getData(ScaryMonstersAddon.PARTS).equals(preset)
                                && user.getHealth() == 10 && PlayerForms.form(user).orElseThrow() == originalForm,
                        "The head failed to change alone, altered the preset or restarted the morph");
                checkSavedOverlay(h, user);
                h.assertTrue(provider().reconcile(head.context(RestoreContext.Reason.LOAD, 0), head.receipt) == RestoreOutcome.ACTIVE,
                        "A loaded overlay was lost");
                var undo = head.context(RestoreContext.Reason.MANUAL, 0);
                h.assertTrue(provider().restore(undo, new Receipt(2, head.receipt.data())) == RestoreOutcome.UNAVAILABLE
                                && DinosaurParts.effective(user).equals(aquatic), "Unknown receipt changed this morph");
                h.assertTrue(new ChoosePartPayload(Part.HEAD, Body.FLYING).apply(user) && DinosaurParts.effective(user).equals(aquatic),
                        "Editing the preset broke the active overlay");
                var changed = preset.with(Part.HEAD, Body.FLYING);
                h.assertTrue(provider().restore(undo, head.receipt) == RestoreOutcome.RESTORED
                                && provider().restore(undo, head.receipt) == RestoreOutcome.FINISHED
                                && DinosaurParts.effective(user).equals(changed) && sent.getLast().equals(changed)
                                && !breathesUnderwater(h, user) && user.getHealth() == 10,
                        "Undo failed to reveal the edited preset or replayed the form");

                grantStand(h, f.other);
                ScaryMonstersService.enableDinosaurForm(f.other);
                var writerParts = DinosaurParts.effective(f.other);
                h.assertTrue(ready(h, request(f.other, f.other, MORPH, "head_aquatic"), 2400).price().intent()
                        == OperationSchema.Intent.BENEFICIAL, "A change of one's own morph is not a beneficial write");
                // R775: taking another player's wings is the grounding's kind of change, hostile and as short
                var selected = request(f.other, user, MORPH, "torso_aquatic");
                var preview = ready(h, selected, 300);
                h.assertTrue(preview.price().intent() == OperationSchema.Intent.HOSTILE,
                        "A write that takes another player's wings passed as beneficial");
                var missing = new WriteRequest(selected.level(), f.other, selected.gameTime(), MORPH, HANDLER,
                        selected.target(), selected.route(), selected.parameters(), selected.tier(), WriteRequest.Evidence.NONE);
                h.assertTrue(preview.participants().getFirst().subject().equals(selected.target())
                                && provider().plan(missing) instanceof Refusal
                                && provider().apply(apply(missing, 300), preview) instanceof Refusal
                                && DinosaurParts.effective(user).equals(changed) && user.mayFly(),
                        "A player without contact evidence could change another morph");
                var torso = commit(h, selected, preview, 300);
                h.assertTrue(!user.mayFly() && user.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY) == 1
                                && DinosaurParts.effective(f.other).equals(writerParts)
                                && user.getData(ScaryMonstersAddon.PARTS).equals(changed) && user.getHealth() == 10,
                        "The write must affect only the selected player's temporary trait");
                h.assertTrue(provider().reconcile(torso.context(RestoreContext.Reason.LOAD, 300), torso.receipt)
                                == RestoreOutcome.FINISHED && user.mayFly() && DinosaurParts.effective(user).equals(changed),
                        "An expired torso write survived load");
                var stale = ready(h, selected, 300);
                ScaryMonstersService.disableDinosaurForm(user, true);
                h.assertTrue(provider().plan(selected) instanceof Refusal
                                && provider().apply(apply(selected, 300), stale) instanceof Refusal
                                && PlayerForms.form(user).isEmpty() && DinosaurParts.effective(f.other).equals(writerParts),
                        "A closed form accepted a write or redirected it to the writer");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", batch = "scary_part_form", timeoutTicks = TIMEOUT)
    public static void groundPartReleasesOnlyItsOwnLayerAndExpires(GameTestHelper helper) {
        GameTestChunkTickets.aroundOrigin(helper).whenTicking(() -> {}, h -> {
            Fixture f = new Fixture(h, "Ground");
            try {
                f.start();
                var user = f.user;
                var preset = user.getData(ScaryMonstersAddon.PARTS);
                var hostile = request(f.other, user, GROUND, "torso");
                var stale = ready(h, hostile, 300);
                ScaryMonstersService.disableDinosaurForm(user, true);
                h.assertTrue(provider().plan(hostile) instanceof Refusal, "A closed morph was still eligible");
                ScaryMonstersService.enableDinosaurForm(user);
                user.setHealth(10);
                h.assertTrue(provider().apply(apply(hostile, 300), stale) instanceof Refusal
                                && provider().plan(request(user, user, GROUND, "torso")) instanceof Refusal
                                && provider().plan(request(f.other, user, GROUND, "head")) instanceof Refusal
                                && user.mayFly() && DinosaurParts.effective(user).equals(preset),
                        "A stale, self-directed or already-ground write changed this morph");
                var tail = request(user, user, MORPH, "tail_flying");
                var original = commit(h, tail, ready(h, tail, 2400), 2400);
                var lower = preset.with(Part.TAIL, Body.FLYING);
                var revertTail = request(f.other, user, GROUND, "tail");
                var upper = commit(h, revertTail, ready(h, revertTail, 300), 300);
                h.assertTrue(user.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER) == 1 && user.mayFly()
                                && DinosaurParts.effective(user).equals(lower.with(Part.TAIL, Body.GROUND))
                                && user.getData(ScaryMonstersAddon.PARTS).equals(preset) && user.getHealth() == 10,
                        "Grounding one part affected another trait, health or the saved preset");
                h.assertTrue(provider().restore(upper.context(RestoreContext.Reason.MANUAL, 0), upper.receipt) == RestoreOutcome.RESTORED
                                && user.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER) == 0
                                && DinosaurParts.effective(user).equals(lower), "Undo lost a covered self write");
                h.assertTrue(provider().restore(original.context(RestoreContext.Reason.MANUAL, 0), original.receipt)
                                == RestoreOutcome.RESTORED && DinosaurParts.effective(user).equals(preset),
                        "Removing the earlier layer lost the live baseline");
                var shortened = commit(h, hostile, ready(h, hostile, 300), 1);
                h.assertTrue(!user.mayFly() && user.getData(ScaryMonstersAddon.EFFECTIVE_PARTS).torso() == Body.GROUND,
                        "The committed ground torso retained flight or the old rendering view");
                h.startSequence().thenIdle(2).thenExecute(() -> {
                    try {
                        user.doTick();
                        h.assertTrue(user.mayFly() && DinosaurParts.effective(user).equals(preset) && user.getHealth() == 10
                                        && provider().restore(shortened.context(RestoreContext.Reason.EXPIRED, 2), shortened.receipt)
                                                == RestoreOutcome.FINISHED,
                                "Native expiry did not release the hostile overlay at the host deadline");
                        checkPossession(h, f);
                    } finally {
                        f.close();
                    }
                }).thenSucceed();
            } catch (RuntimeException | Error failure) {
                f.close();
                throw failure;
            }
        });
    }

    private static void checkPossession(GameTestHelper h, Fixture f) {
        var user = f.user;
        var hostile = request(f.other, user, GROUND, "torso");
        var plan = ready(h, hostile, 300);
        var saved = user.getData(ScaryMonstersAddon.PARTS);
        ScaryMonstersService.convert(f.other.getUUID(), user, DinosaurKinds.get(false, DinosaurKinds.id("triceratops")));
        var host = (ScaryDinosaurEntity) user.getVehicle();
        try {
            h.assertTrue(host != null && PlayerVessels.isBound(user) && provider().plan(hostile) instanceof Refusal
                            && provider().apply(apply(hostile, 300), plan) instanceof Refusal && user.getVehicle() == host
                            && user.getData(ScaryMonstersAddon.PARTS).equals(saved) && DinosaurParts.effective(user).equals(DinosaurParts.RAPTOR),
                    "Grounding a captive changed the preset, the host or the suspended morph");
        } finally {
            if (host != null) {
                ScaryMonstersService.releasePossessedPlayer(user, host);
                host.discard();
            }
        }
    }

    private static boolean breathesUnderwater(GameTestHelper h, OnlinePlayer player) {
        BlockPos eyes = BlockPos.containing(player.getEyePosition());
        var level = player.serverLevel();
        var previous = level.getBlockState(eyes);
        try {
            level.setBlockAndUpdate(eyes, Blocks.WATER.defaultBlockState());
            player.doTick();
            h.assertTrue(player.isEyeInFluidType(NeoForgeMod.WATER_TYPE.value()), "Fixture missed the water");
            var event = new LivingBreatheEvent(player, false, 1, 0);
            DinosaurParts.breathe(event);
            return event.canBreathe();
        } finally {
            level.setBlockAndUpdate(eyes, previous);
        }
    }

    private static List<DinosaurParts> watchParts(OnlinePlayer user) {
        var sent = new ArrayList<DinosaurParts>();
        user.observePackets(packet -> {
            if (!(packet instanceof ClientboundCustomPayloadPacket custom)
                    || !(custom.payload() instanceof SyncAttachmentsPayload payload)
                    || !payload.types().equals(List.of(ScaryMonstersAddon.EFFECTIVE_PARTS.get()))) return;
            var buffer = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(payload.syncPayload()), user.registryAccess());
            try {
                if (buffer.readBoolean()) sent.add(DinosaurParts.STREAM_CODEC.decode(buffer));
            } finally {
                buffer.release();
            }
        });
        return sent;
    }

    private static void checkSavedOverlay(GameTestHelper h, ServerPlayer player) {
        String id = "scary_monsters:morph_overlays";
        var saved = player.serializeAttachments(player.registryAccess());
        h.assertTrue(saved != null && saved.contains(id) && !saved.contains("scary_monsters:effective_parts"),
                "The overlay was lost or the rendering cache was saved");
        var isolated = new CompoundTag();
        isolated.put(id, saved.getCompound(id).copy());
        var loaded = new AttachmentHolder.AsField(player);
        loaded.deserializeInternal(player.registryAccess(), isolated);
        h.assertTrue(isolated.equals(loaded.serializeAttachments(player.registryAccess())),
                "The native generation, ownership or deadline changed on reload");
    }

    private static OverwriteProvider provider() {
        return OverwriteProviders.find(HANDLER).orElseThrow().provider();
    }

    private static WriteRequest.Parameters parameters(String option) {
        return new WriteRequest.Parameters(0, option, "", false, Map.of());
    }

    private static WriteRequest request(ServerPlayer writer, ServerPlayer target, ResourceLocation operation, String option) {
        boolean self = writer == target;
        var subject = new SubjectRef.Entity(self ? SubjectRef.Kind.SELF : SubjectRef.Kind.PLAYER,
                target.level().dimension().location(), target.getUUID());
        var evidence = new WriteRequest.Evidence(Optional.empty(), self ? Optional.empty() : Optional.of(target.position()),
                Optional.empty(), Optional.empty());
        return new WriteRequest(writer.serverLevel(), writer, writer.server.overworld().getGameTime(), operation,
                HANDLER, subject, self ? WriteRequest.Route.SELF : WriteRequest.Route.CONTACT, parameters(option),
                new TierView(Set.of(), Map.of(), Map.of(), false), evidence);
    }

    private static WritePlan.Ready ready(GameTestHelper h, WriteRequest request, long ticks) {
        var result = provider().plan(request);
        h.assertTrue(result instanceof WritePlan.Ready plan && plan.durationTicks() == ticks
                        && plan.participants().size() == 1 && plan.price().units() == 1,
                "Unexpected plan for " + request.operationId() + ": " + result);
        return (WritePlan.Ready) result;
    }

    private static ApplyContext apply(WriteRequest request, long ticks) {
        return new ApplyContext(request, UUID.randomUUID(), request.gameTime(),
                OptionalLong.of(request.gameTime() + ticks), Optional.empty());
    }

    private static Applied commit(GameTestHelper h, WriteRequest request, WritePlan.Ready plan, long ticks) {
        var context = apply(request, ticks);
        var result = provider().apply(context, plan);
        h.assertTrue(result instanceof Receipt, "Could not commit " + request.operationId() + ": " + result);
        return new Applied(context, plan, (Receipt) result);
    }

    private record Applied(ApplyContext apply, WritePlan.Ready plan, Receipt receipt) {
        RestoreContext context(RestoreContext.Reason reason, long elapsed) {
            var request = apply.request();
            return new RestoreContext(request.server(), apply.recordId(), request.writer().getUUID(), request.operationId(),
                    HANDLER, plan.effective(), plan.participants(), plan.dependency(), apply.gameTime(), apply.expiresAt(),
                    apply.realmSession(), apply.gameTime() + elapsed, Optional.empty(), reason);
        }
    }

    private static void grantStand(GameTestHelper h, ServerPlayer player) {
        h.assertTrue(StandPowerTransitions.insert(PowerClass.STAND.attachGet(player),
                new StandInstance(ScaryMonstersAddon.SCARY_MONSTERS.get())).status()
                == StandPowerTransitions.Status.APPLIED, "Could not grant Scary Monsters");
    }

    private static final class Fixture implements AutoCloseable {
        final OnlinePlayer user;
        final OnlinePlayer other;

        Fixture(GameTestHelper h, String name) {
            var frame = ScaryOwnerDeathGameTests.frame(h);
            user = ScaryOwnerDeathGameTests.onlinePlayer(h, name + "User", frame.origin, GameType.SURVIVAL);
            try {
                grantStand(h, user);
                other = ScaryOwnerDeathGameTests.onlinePlayer(h, name + "Writer", frame.at(2, 0, 0), GameType.SURVIVAL);
            } catch (RuntimeException | Error failure) {
                user.close();
                throw failure;
            }
        }

        void start() {
            new ChoosePartPayload(Part.TORSO, Body.FLYING).apply(user);
            new ChoosePartPayload(Part.TAIL, Body.AQUATIC).apply(user);
            ScaryMonstersService.enableDinosaurForm(user);
            user.setHealth(10);
        }

        @Override
        public void close() {
            user.observePackets(null);
            ScaryMonstersService.cleanupAll(user);
            ScaryMonstersService.cleanupAll(other);
            other.close();
            user.close();
        }
    }
}
