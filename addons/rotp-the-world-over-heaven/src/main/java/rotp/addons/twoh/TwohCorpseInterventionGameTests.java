package rotp.addons.twoh;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.net.OverwriteFxPayload;
import rotp.addons.twoh.net.OverwriteWire.FxKind;
import rotp.addons.twoh.net.OverwriteWire.TargetMode;
import rotp.addons.twoh.overwrite.CorpseInterventions;
import rotp.addons.twoh.overwrite.CorpseMiracles;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteStates;
import rotp.core.init.ModDamageTypes;
import rotp.core.powersystem.PowerClass;
import rotp.core.util.functions.DamageUtil;
import top.theillusivec4.curios.api.CuriosApi;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TwohCorpseInterventionGameTests {
    private static final ResourceLocation SIGHT = TheWorldOverHeavenAddon.id("corpse_visibility");
    private static final ResourceLocation PULL = TheWorldOverHeavenAddon.id("corpse_resonance_pull");
    private static final ResourceLocation REARRANGE = TheWorldOverHeavenAddon.id("corpse_rearrangement");
    private static final ResourceLocation HANDOVER = TheWorldOverHeavenAddon.id("corpse_erosion_handover");
    private static final ResourceLocation SUPPRESS = TheWorldOverHeavenAddon.id("corpse_passive_suppression");
    private static final ResourceLocation UNSLOT = TheWorldOverHeavenAddon.id("corpse_force_unslot");
    private static final ResourceLocation HEART = ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_heart");
    private static final List<ResourceLocation> HANDOVER_PARTS = List.of(CorpsePower.RIGHT_EYE, CorpsePower.LEFT_EYE,
            CorpsePower.PART_IDS.get(0), CorpsePower.PART_IDS.get(2), CorpsePower.PART_IDS.get(4), CorpsePower.PART_IDS.get(5));
    private static final String BATCH = "twohCorpseInterventions";
    private static final String NOT_YET = "gui.rotp_twoh.external.unavailable";
    private static final String CHANGED_HANDS = "message.rotp_twoh.corpse.custody_changed";

    private TwohCorpseInterventionGameTests() {}

    @GameTest(template = "empty", batch = BATCH)
    public static void corpseWritesRefuseForeignPlayersBeforeQuoting(GameTestHelper helper) {
        var writer = new TwohMockPlayer(helper);
        var foreign = new TwohMockPlayer(helper);
        var operations = List.of(SIGHT, PULL, REARRANGE, SUPPRESS, UNSLOT, HANDOVER);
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
            // Login gifts can precede the issued parts. Keep using their original slots even after absorption.
            int firstSlot = fixture.slot(CorpsePower.PART_IDS.get(0));
            int secondSlot = fixture.slot(CorpsePower.PART_IDS.get(1));
            var inscription = Component.literal("Original inscription");
            inventory.getItem(firstSlot).set(DataComponents.CUSTOM_NAME, inscription);
            UUID first = corpseToken(inventory.getItem(firstSlot));
            UUID second = corpseToken(inventory.getItem(secondSlot));
            String firstOption = CorpsePower.PART_IDS.get(0).toString();
            String secondOption = CorpsePower.PART_IDS.get(1).toString();
            var curios = CuriosApi.getCuriosInventory(writer).orElseThrow();
            int eyeSlot = fixture.slot(CorpsePower.RIGHT_EYE);
            ItemStack eye = inventory.removeItemNoUpdate(eyeSlot);
            try {
                curios.setEquippedCurio("twoh_fixture", 0, eye);
                helper.assertTrue(curios.findFirstCurio(eye.getItem()).isPresent(), "The foreign Curios slot was empty");
                helper.assertValueEqual(CorpseInterventions.quote(writer, writer, REARRANGE, firstOption),
                        new CorpseInterventions.Quote(Code.CORPSE_ALL_NINE_REQUIRED, 0),
                        "A part moved to Curios still authorized rearrangement");
            } finally {
                curios.setEquippedCurio("twoh_fixture", 0, ItemStack.EMPTY);
                inventory.setItem(eyeSlot, eye);
            }
            helper.assertTrue(CorpseInterventions.apply(writer, writer, REARRANGE, firstOption, 50),
                    "The writer's own body slot refused to absorb the genuine part");
            helper.assertTrue(CorpseInterventions.apply(writer, writer, REARRANGE, secondOption, 50),
                    "A second independent body slot refused its part");
            var firstRecord = written(helper, writer, REARRANGE, firstOption);
            var secondRecord = written(helper, writer, REARRANGE, secondOption);
            helper.assertTrue(inventory.getItem(firstSlot).isEmpty() && inventory.getItem(secondSlot).isEmpty()
                    && CorpsePower.absorbedParts(writer) == 2, "Rearrangement did not absorb both selected originals");
            inventory.setItem(firstSlot, new ItemStack(Items.DIRT));
            online.sent().clear();
            helper.assertTrue(!OverwriteStates.restore(writer, firstRecord.id()) && told(online).isEmpty(),
                    "An operator's undo that cannot be done told the writer " + told(online));
            helper.assertFalse(OverwriteStates.restore(writer, writer, firstRecord.id()), "Restore overwrote an occupied slot");
            helper.assertValueEqual(told(online), List.of(NOT_YET), "What the writer is told, who still has the part");
            helper.assertTrue(inventory.getItem(firstSlot).is(Items.DIRT) && CorpsePower.absorbedParts(writer) == 2,
                    "A refused restore changed inventory or absorbed parts");
            inventory.setItem(firstSlot, ItemStack.EMPTY);
            helper.assertTrue(OverwriteStates.restore(writer, firstRecord.id()) && OverwriteStates.restore(writer, secondRecord.id()),
                    "Could not restore both legal slots");
            helper.assertValueEqual(corpseToken(inventory.getItem(firstSlot)), first, "First restored UUID");
            helper.assertValueEqual(inventory.getItem(firstSlot).get(DataComponents.CUSTOM_NAME), inscription, "Restored inscription");
            helper.assertValueEqual(corpseToken(inventory.getItem(secondSlot)), second, "Second restored UUID");
            helper.assertValueEqual(CorpsePower.absorbedParts(writer), 0, "Restored parts still counted as absorbed");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void erosionHandoverRestoresTheOriginalToTheLivingHolder(GameTestHelper helper)
            throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        try (var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
                var fixture = new IssuedCorpse(online.player)) {
            var writer = online.player;
            PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
            fixture.carry(helper, HANDOVER_PARTS);
            var npc = fixture.carrier(helper, EntityType.ZOMBIE, HEART);
            var original = npc.getMainHandItem();
            var inscription = Component.literal("Erosion handover witness");
            original.set(DataComponents.CUSTOM_NAME, inscription);
            UUID token = corpseToken(original);
            refused(helper, writer, npc, HANDOVER, 80, Code.NO_PERMISSION);
            TwohErosion.apply(writer, npc, null);
            helper.assertTrue(npc.hasEffect(TwohErosion.ERODED), "The carrier was not eroded");
            var inventory = writer.getInventory();
            int armSlot = fixture.slot(HANDOVER_PARTS.getLast());
            var arm = inventory.removeItemNoUpdate(armSlot);
            refused(helper, writer, npc, HANDOVER, 80, Code.CORPSE_PART_REQUIRED);
            inventory.setItem(armSlot, arm);
            fixture.carry(helper, List.of(CorpsePower.PART_IDS.get(8)));
            int eyeSlot = fixture.slot(CorpsePower.RIGHT_EYE);
            var eye = inventory.removeItemNoUpdate(eyeSlot);
            refused(helper, writer, npc, HANDOVER, 80, Code.CORPSE_PART_REQUIRED);
            inventory.setItem(eyeSlot, eye);
            npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(original.getItem()));
            refused(helper, writer, npc, HANDOVER, 80, Code.TARGET_LOST);
            helper.assertTrue(corpseToken(npc.getMainHandItem()) == null, "Handover issued an unmarked part");
            npc.setItemSlot(EquipmentSlot.MAINHAND, original);

            helper.assertTrue(CorpseInterventions.apply(writer, npc, HANDOVER, "", 80), "Eroded handover failed");
            var record = npcRecord(helper, writer, npc, HANDOVER, 80);
            int transferred = fixture.revision(helper, token, writer, "STACK");
            helper.assertTrue(npc.getMainHandItem().isEmpty() && carried(writer, token) == 1,
                    "Handover did not move exactly one original to the writer");
            helper.assertFalse(OverwriteStates.restore(npc, record.id()), "Restore took the writer's part without an actor");
            npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIRT));
            helper.assertFalse(OverwriteStates.restore(writer, npc, record.id()), "Restore replaced occupied equipment");
            helper.assertTrue(npc.getMainHandItem().is(Items.DIRT) && carried(writer, token) == 1,
                    "Failed restore changed the occupied hand or removed the original");
            npc.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            helper.assertTrue(OverwriteStates.restore(writer, npc, record.id()), "Could not retry the handover restore");
            helper.assertTrue(carried(writer, token) == 0 && token.equals(corpseToken(npc.getMainHandItem()))
                    && inscription.equals(npc.getMainHandItem().get(DataComponents.CUSTOM_NAME)),
                    "The living holder did not recover the same inscribed part");
            helper.assertTrue(fixture.revision(helper, token, npc, "STACK") > transferred,
                    "Restoring handover reused the writer's custody revision");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void defeatingFistHandoverRestoresAtTheDeathSite(GameTestHelper helper)
            throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        try (var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
                var fixture = new IssuedCorpse(online.player)) {
            var writer = online.player;
            var power = PowerClass.STAND.attachGet(writer);
            var type = TheWorldOverHeavenAddon.TWOH.get();
            power.setStand(type);
            helper.assertTrue(type.summon(writer, power), "Could not summon TWOH for a defeating punch");
            fixture.carry(helper, HANDOVER_PARTS);
            var npc = fixture.carrier(helper, EntityType.BAT, HEART);
            var site = npc.position();
            UUID token = corpseToken(npc.getMainHandItem());
            TwohSoulEnergy.set(writer, 200);
            TwohOverwriteOrder.select(writer, new TwohOverwriteOrder(HANDOVER, TargetMode.CROSSHAIR,
                    0, "", "", false, null), -1);
            var stand = TwohOverwriteRuntime.standFor(writer);
            helper.assertTrue(stand != null, "The selected handover did not have a usable Stand");
            var punch = DamageUtil.make(helper.getLevel(), ModDamageTypes.STAND_ATTACK, stand);
            online.sent().clear();
            helper.assertTrue(npc.hurt(punch, 1000.0F) && npc.isDeadOrDying(), "The selected punch was not lethal");
            var shown = online.sent().stream().filter(ClientboundCustomPayloadPacket.class::isInstance)
                    .map(packet -> ((ClientboundCustomPayloadPacket) packet).payload())
                    .filter(OverwriteFxPayload.class::isInstance).map(OverwriteFxPayload.class::cast)
                    .filter(fx -> fx.kind() == FxKind.SUCCESS).toList();
            helper.assertTrue(shown.size() == 1 && shown.getFirst().targets().getFirst().entityId() == npc.getId()
                            && shown.getFirst().operations().getFirst().operationId().equals(HANDOVER),
                    "The handover of a defeating punch has no picture on the defeated: " + shown);
            var record = npcRecord(helper, writer, writer, HANDOVER, 80);
            helper.assertTrue(carried(writer, token) == 1 && npc.getMainHandItem().isEmpty()
                    && fixture.dropsNear(npc, token).isEmpty(), "Death did not settle the handover exactly once");
            npc.discard();
            helper.assertTrue(OverwriteStates.restore(writer, record.id()), "Defeated holder removal broke restore");
            var returned = fixture.dropsNear(npc, token);
            helper.assertTrue(carried(writer, token) == 0 && returned.size() == 1 && returned.getFirst().isInvulnerable()
                    && returned.getFirst().position().distanceToSqr(site) < 1,
                    "Restore did not return one protected original to the death site");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void suppressionSilencesOnlyTheWeakerHoldersPassives(GameTestHelper helper)
            throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        try (var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
                var fixture = new IssuedCorpse(online.player)) {
            var writer = online.player;
            PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
            fixture.carry(helper, List.of(CorpsePower.LEFT_EYE));
            var npc = fixture.carrier(helper, EntityType.ZOMBIE, HEART);
            UUID token = corpseToken(npc.getMainHandItem());
            var heart = MethodHandles.publicLookup().findStatic(Class.forName("rotp.addons.d4c.D4CCorpseService"),
                    "hasHeart", MethodType.methodType(boolean.class, LivingEntity.class));
            helper.assertTrue((boolean) IssuedCorpse.invoke(heart, npc), "The held heart conferred no passive");
            refused(helper, writer, npc, SUPPRESS, 30, Code.CORPSE_PART_REQUIRED);
            fixture.carry(helper, List.of(CorpsePower.RIGHT_EYE));
            var boss = fixture.carrier(helper, EntityType.WITHER, CorpsePower.PART_IDS.get(0));
            refused(helper, writer, boss, SUPPRESS, 30, Code.WRONG_TARGET);
            var loveTrain = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceKey.create(Registries.MOB_EFFECT,
                    ResourceLocation.fromNamespaceAndPath("rotp_d4c", "love_train"))).orElseThrow();
            helper.assertTrue(npc.addEffect(new MobEffectInstance(loveTrain, 100)), "Could not protect the carrier");
            refused(helper, writer, npc, SUPPRESS, 30, Code.PROTECTED);
            helper.assertTrue(npc.removeEffect(loveTrain), "Could not remove Love Train");

            helper.assertTrue(CorpseInterventions.apply(writer, npc, SUPPRESS, "", 30), "Suppression failed");
            var record = npcRecord(helper, writer, npc, SUPPRESS, 30);
            helper.assertValueEqual(record.expiresGameTime() - record.createdGameTime(), 300L, "Suppression duration");
            helper.assertFalse((boolean) IssuedCorpse.invoke(heart, npc), "The heart passive survived suppression");
            helper.assertTrue(token.equals(corpseToken(npc.getMainHandItem()))
                    && CorpseMiracles.resists(new TwohMockPlayer(helper), npc),
                    "Suppression removed custody or the part's resistance");
            helper.assertTrue(OverwriteStates.restore(npc, record.id()) && (boolean) IssuedCorpse.invoke(heart, npc),
                    "Ledger reversal did not return the heart passive");
            refused(helper, writer, npc, SUPPRESS, 30, Code.ALREADY_EXISTS);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void forceUnslotUsesTheFreeHandAndRejectsAStaleRevision(GameTestHelper helper)
            throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        try (var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
                var fixture = new IssuedCorpse(online.player)) {
            var writer = online.player;
            PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
            fixture.carry(helper, List.of(CorpsePower.LEFT_EYE, CorpsePower.PART_IDS.get(0)));
            var npc = fixture.carrier(helper, EntityType.ZOMBIE, HEART);
            var inscription = Component.literal("Dislodged heart");
            npc.getMainHandItem().set(DataComponents.CUSTOM_NAME, inscription);
            var original = npc.getMainHandItem().copy();
            UUID token = corpseToken(original);
            var absorb = MethodHandles.publicLookup().findStatic(Class.forName("rotp.addons.d4c.D4CNpcCustody"),
                    "absorb", MethodType.methodType(boolean.class, LivingEntity.class, ItemStack.class));
            helper.assertTrue((boolean) IssuedCorpse.invoke(absorb, npc, npc.getMainHandItem())
                    && npc.getMainHandItem().isEmpty() && CorpsePower.absorbedParts(npc) == 1,
                    "NPC did not absorb the original from its hand");
            int absorbed = fixture.revision(helper, token, npc, "ABSORBED");
            refused(helper, writer, npc, UNSLOT, 90, Code.CORPSE_PART_REQUIRED);
            fixture.carry(helper, List.of(CorpsePower.PART_IDS.get(2)));
            npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIRT));
            npc.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.STONE));
            refused(helper, writer, npc, UNSLOT, 90, Code.LIMIT_REACHED);
            helper.assertTrue(npc.getMainHandItem().is(Items.DIRT) && npc.getOffhandItem().is(Items.STONE)
                    && CorpsePower.absorbedParts(npc) == 1, "Unslot displaced equipment or lost the absorbed part");
            npc.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);

            helper.assertTrue(CorpseInterventions.apply(writer, npc, UNSLOT, "", 90), "Force unslot failed");
            var record = npcRecord(helper, writer, npc, UNSLOT, 90);
            var extracted = npc.getOffhandItem();
            int released = fixture.revision(helper, token, npc, "STACK");
            helper.assertTrue(released > absorbed && CorpsePower.absorbedParts(npc) == 0
                    && npc.getMainHandItem().is(Items.DIRT) && token.equals(corpseToken(extracted))
                    && inscription.equals(extracted.get(DataComponents.CUSTOM_NAME))
                    && carried(writer, token) == 0 && fixture.dropsNear(npc, token).isEmpty(),
                    "Unslot did not move one original into the carrier's only free hand");
            npc.setItemSlot(EquipmentSlot.OFFHAND, original);
            helper.assertFalse(OverwriteStates.restore(npc, record.id()), "Restore accepted an old copy of the same token");
            npc.setItemSlot(EquipmentSlot.OFFHAND, extracted);
            helper.assertTrue(OverwriteStates.restore(npc, record.id()) && npc.getOffhandItem().isEmpty()
                    && CorpsePower.absorbedParts(npc) == 1 && fixture.revision(helper, token, npc, "ABSORBED") > released,
                    "Ledger reversal failed to return the exact part to the body");
            refused(helper, writer, npc, UNSLOT, 90, Code.ALREADY_EXISTS);
        }
        helper.succeed();
    }

    // Legs and eyes were pairs once, and what was written on one of them stands in the saves of that time.
    @GameTest(template = "empty", batch = BATCH)
    public static void theWriteOnAPartOfAnOlderVersionLeavesTheList(GameTestHelper helper) throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        try (var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
                var fixture = new IssuedCorpse(online.player)) {
            var writer = online.player;
            PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
            fixture.carry(helper, CorpsePower.PART_IDS);
            for (String gone : List.of("saint_corpse_legs", "saint_corpse_eyes")) {
                var part = gone.endsWith("legs") ? CorpsePower.LEFT_LEG : CorpsePower.LEFT_EYE;
                helper.assertTrue(CorpseInterventions.apply(writer, writer, REARRANGE, part.toString(), 50), "Could not move " + part);
                var old = ofOlderVersion(writer, written(helper, writer, REARRANGE, part.toString()), gone);
                online.sent().clear();
                helper.assertTrue(OverwriteStates.restore(writer, writer, old.id()) && OverwriteStates.records(writer).isEmpty()
                                && OverwriteStates.authored(writer).isEmpty(), "The write on " + gone + " stays for good");
                helper.assertTrue(told(online).isEmpty() && CorpsePower.absorbedParts(writer) == (gone.endsWith("legs") ? 1 : 2),
                        "Told " + told(online) + ", parts in the body: " + CorpsePower.absorbedParts(writer));
            }
        }
        try (var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
                var fixture = new IssuedCorpse(online.player)) {
            var writer = online.player;
            PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
            fixture.carry(helper, HANDOVER_PARTS);
            var npc = fixture.carrier(helper, EntityType.ZOMBIE, HEART);
            UUID token = corpseToken(npc.getMainHandItem());
            var old = ofOlderVersion(npc, seized(helper, writer, npc), "saint_corpse_legs");
            TwohOverwriteRuntime.restoreOwn(writer, TwohOverwriteView.authoredStateId(old.id()));
            helper.assertTrue(OverwriteStates.records(npc).isEmpty() && OverwriteStates.authored(writer).isEmpty()
                    && carried(writer, token) == 1, "The seizure of an old part stays for good, or took another part back");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = BATCH)
    public static void anUndoThatCannotBeDoneSaysWhy(GameTestHelper helper) throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("rotp_d4c")) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        try (var online = new TwohD4CCorpseGameTests.OnlinePlayer(helper);
                var fixture = new IssuedCorpse(online.player)) {
            var writer = online.player;
            var inventory = writer.getInventory();
            PowerClass.STAND.attachGet(writer).setStand(TheWorldOverHeavenAddon.TWOH.get());
            fixture.carry(helper, HANDOVER_PARTS);

            var npc = fixture.carrier(helper, EntityType.ZOMBIE, HEART);
            var seizure = seized(helper, writer, npc);
            npc.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.DIRT));
            refusedUndo(helper, online, npc, seizure, NOT_YET, "its hand is full");
            npc.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            var heart = inventory.removeItemNoUpdate(fixture.slot(HEART));
            inventory.setItem(30, heart);
            refusedUndo(helper, online, npc, seizure, NOT_YET, "the part lies in another slot");
            inventory.setItem(30, ItemStack.EMPTY);
            var other = new TwohMockPlayer(helper);
            other.getInventory().setItem(0, heart);
            IssuedCorpse.invoke(fixture.reconcile, other);
            refusedUndo(helper, online, npc, seizure, CHANGED_HANDS, "another player has the part");
            other.getInventory().clearContent();

            var spine = CorpsePower.PART_IDS.get(8);
            var second = fixture.carrier(helper, EntityType.HUSK, spine);
            var absorbed = seized(helper, writer, second);
            int slot = fixture.slot(spine);
            var absorb = MethodHandles.publicLookup().findStatic(Class.forName("rotp.addons.d4c.D4CCorpseEvents"),
                    "absorb", MethodType.methodType(ItemStack.class, ServerPlayer.class, ItemStack.class));
            helper.assertTrue(((ItemStack) IssuedCorpse.invoke(absorb, writer, inventory.getItem(slot))).isEmpty(), "Not absorbed");
            inventory.setItem(slot, ItemStack.EMPTY);
            refusedUndo(helper, online, second, absorbed, NOT_YET, "the part is in the writer's body");

            var third = fixture.carrier(helper, EntityType.ZOMBIE, CorpsePower.LEFT_LEG);
            var takeIn = MethodHandles.publicLookup().findStatic(Class.forName("rotp.addons.d4c.D4CNpcCustody"),
                    "absorb", MethodType.methodType(boolean.class, LivingEntity.class, ItemStack.class));
            helper.assertTrue((boolean) IssuedCorpse.invoke(takeIn, third, third.getMainHandItem())
                    && CorpseInterventions.apply(writer, third, UNSLOT, "", 90), "Force unslot failed");
            var unslotted = npcRecord(helper, writer, third, UNSLOT, 90);
            helper.assertTrue((boolean) IssuedCorpse.invoke(takeIn, third, third.getMainHandItem()), "Not absorbed again");
            refusedUndo(helper, online, third, unslotted, NOT_YET, "the creature has taken the part in again");

            var drop = fixture.drop(helper, fixture.part(helper, CorpsePower.PART_IDS.get(7)), new Vec3(8, 3, 0));
            Vec3 anchor = drop.position();
            helper.assertTrue(CorpseInterventions.apply(writer, writer, PULL, "", 60), "Corpse Resonance did not apply");
            var pull = written(helper, writer, PULL, "");
            drop.setPos(anchor.add(-2, 0, 0));
            level.setBlockAndUpdate(BlockPos.containing(anchor), Blocks.STONE.defaultBlockState());
            online.sent().clear();
            boolean restored = OverwriteStates.restore(writer, writer, pull.id());
            level.setBlockAndUpdate(BlockPos.containing(anchor), Blocks.AIR.defaultBlockState());
            helper.assertTrue(!restored && told(online).equals(List.of(NOT_YET)), "A blocked old spot: " + restored + ", " + told(online));
            helper.assertTrue(OverwriteStates.restore(writer, writer, pull.id()) && drop.position().equals(anchor),
                    "The free spot did not get its part back");
        }
        helper.succeed();
    }

    /** From his list, as he presses it. The row has to stay, and one line says why. */
    private static void refusedUndo(GameTestHelper helper, TwohD4CCorpseGameTests.OnlinePlayer online, LivingEntity target,
            OverwriteStates.StateRecord record, String reason, String because) {
        online.sent().clear();
        TwohOverwriteRuntime.restoreOwn(online.player, TwohOverwriteView.authoredStateId(record.id()));
        helper.assertTrue(OverwriteStates.find(target, record.id()) != null, "Undone although " + because);
        helper.assertValueEqual(told(online), List.of(reason), "What he is told when " + because);
    }

    private static List<String> told(TwohD4CCorpseGameTests.OnlinePlayer online) {
        return online.sent().stream().filter(ClientboundSystemChatPacket.class::isInstance)
                .map(packet -> ((ClientboundSystemChatPacket) packet).content().getContents())
                .filter(TranslatableContents.class::isInstance).map(words -> ((TranslatableContents) words).getKey())
                .filter(key -> key.startsWith("message.rotp_twoh.corpse.") || key.startsWith("gui.rotp_twoh.external.")).toList();
    }

    private static OverwriteStates.StateRecord seized(GameTestHelper helper, ServerPlayer writer, Mob npc) {
        TwohErosion.apply(writer, npc, null);
        helper.assertTrue(CorpseInterventions.apply(writer, npc, HANDOVER, "", 80), "Eroded handover failed");
        return npcRecord(helper, writer, npc, HANDOVER, 80);
    }

    /** The record as a save of that time has it: on a part that is not there any more. */
    @SuppressWarnings("unchecked")
    private static OverwriteStates.StateRecord ofOlderVersion(LivingEntity target, OverwriteStates.StateRecord now, String part) {
        var old = new OverwriteStates.StateRecord(now.id(), now.author(), now.authorName(), now.operation(), now.handler(),
                "rotp_d4c:" + part, now.magnitude(), now.target(), now.createdGameTime(), now.soulsPaid(), now.hostile(),
                now.modifiers(), now.expiresGameTime(), now.effectValue(), now.realm(), now.corpseData());
        var records = (AttachmentType<List<OverwriteStates.StateRecord>>) NeoForgeRegistries.ATTACHMENT_TYPES
                .get(TheWorldOverHeavenAddon.id("overwrites"));
        target.setData(records, List.of(old));
        return old;
    }

    private static int carried(ServerPlayer writer, UUID token) {
        return writer.getInventory().items.stream().filter(stack -> token.equals(corpseToken(stack)))
                .mapToInt(ItemStack::getCount).sum();
    }

    private static void refused(GameTestHelper helper, ServerPlayer writer, LivingEntity target,
            ResourceLocation operation, long price, Code expected) {
        helper.assertValueEqual(CorpseInterventions.quote(writer, target, operation, ""),
                new CorpseInterventions.Quote(expected, 0), "Refusal for " + operation);
        helper.assertFalse(CorpseInterventions.apply(writer, target, operation, "", price),
                "Refused write applied at the full price for " + operation);
        helper.assertTrue(OverwriteStates.records(target).stream().noneMatch(row -> row.operation().equals(operation))
                && OverwriteStates.authored(writer).stream().noneMatch(row -> row.operation().equals(operation)),
                "Refusal left a ledger record for " + operation);
    }

    private static OverwriteStates.StateRecord npcRecord(GameTestHelper helper, ServerPlayer writer,
            LivingEntity anchor, ResourceLocation operation, long price) {
        var records = OverwriteStates.records(anchor).stream().filter(row -> row.operation().equals(operation)).toList();
        helper.assertValueEqual(records.size(), 1, "Ledger records for " + operation);
        var record = records.getFirst();
        helper.assertTrue(record.corpseData() != null && writer.getUUID().equals(record.author())
                && anchor.getUUID().equals(record.target()) && record.soulsPaid() == price
                && OverwriteStates.authored(writer).stream().anyMatch(row -> row.id().equals(record.id())),
                "The writer's ledger did not bind the receipt, target and cost for " + operation);
        return record;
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
    static final class IssuedCorpse implements AutoCloseable {
        private final ServerPlayer player;
        private final Object registry;
        private final boolean oldEnforcement;
        private final MethodHandle setEnforcement;
        private final MethodHandle allocate;
        private final MethodHandle reconcile;
        private final List<ItemStack> issued = new ArrayList<>();
        private final List<ItemEntity> drops = new ArrayList<>();
        private record Carrier(Mob mob, UUID token) {}
        private final List<Carrier> carriers = new ArrayList<>();

        IssuedCorpse(ServerPlayer player) throws ReflectiveOperationException {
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

        void carry(GameTestHelper helper, List<ResourceLocation> parts) throws ReflectiveOperationException {
            for (ResourceLocation id : parts) {
                player.getInventory().setItem(player.getInventory().getFreeSlot(), part(helper, id));
            }
            invoke(reconcile, player);
        }

        // Login rewards can occupy hotbar slots before the first part is issued.
        private int slot(ResourceLocation id) {
            var items = player.getInventory().items;
            var item = BuiltInRegistries.ITEM.get(id);
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).is(item) && corpseToken(items.get(i)) != null) return i;
            }
            throw new AssertionError("Missing original in the writer's inventory: " + id);
        }

        Mob carrier(GameTestHelper helper, EntityType<? extends Mob> type, ResourceLocation part)
                throws ReflectiveOperationException {
            var npc = type.create(helper.getLevel());
            helper.assertTrue(npc != null, "Could not create the NPC carrier");
            npc.setPos(player.position().add(2, 0, 0));
            npc.setNoGravity(true);
            npc.removeFreeWill();
            npc.setItemSlot(EquipmentSlot.MAINHAND, part(helper, part));
            carriers.add(new Carrier(npc, corpseToken(npc.getMainHandItem())));
            helper.assertTrue(helper.getLevel().addFreshEntity(npc), "Could not spawn the NPC carrier");
            return npc;
        }

        private int revision(GameTestHelper helper, UUID token, LivingEntity holder, String state)
                throws ReflectiveOperationException {
            var original = issued.stream().filter(stack -> token.equals(corpseToken(stack))).findFirst().orElseThrow();
            var entries = (List<?>) registry.getClass().getMethod("instances", Item.class).invoke(registry, original.getItem());
            for (Object entry : entries) {
                var type = entry.getClass();
                if (!token.equals(type.getMethod("token").invoke(entry))) continue;
                helper.assertTrue(holder.getUUID().equals(type.getMethod("holder").invoke(entry))
                        && state.equals(type.getMethod("state").invoke(entry).toString()), "Wrong registry custody for " + token);
                return (int) type.getMethod("version").invoke(entry);
            }
            throw new IllegalStateException("Original missing from D4C registry " + token);
        }

        private List<ItemEntity> dropsNear(LivingEntity npc, UUID token) {
            return player.serverLevel().getEntitiesOfClass(ItemEntity.class, npc.getBoundingBox().inflate(4),
                    drop -> token.equals(corpseToken(drop.getItem())));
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
                for (var carrier : carriers) {
                    dropsNear(carrier.mob(), carrier.token()).forEach(ItemEntity::discard);
                    carrier.mob().discard();
                }
                drops.forEach(ItemEntity::discard);
                player.getInventory().clearContent();
                for (ItemStack original : issued) TwohD4CCorpseGameTests.releaseIssuedCorpse(player, original);
            } finally {
                invoke(setEnforcement, oldEnforcement);
            }
        }

        static Object invoke(MethodHandle method, Object... arguments) {
            try {
                return method.invokeWithArguments(arguments);
            } catch (Throwable failure) {
                throw new IllegalStateException("D4C corpse fixture call failed", failure);
            }
        }
    }
}
