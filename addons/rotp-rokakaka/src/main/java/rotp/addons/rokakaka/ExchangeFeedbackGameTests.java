package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.addons.rokakaka.ExchangeEdgeGameTests.Scene;
import rotp.addons.rokakaka.ExchangeFeedback.Kind;
import rotp.addons.rokakaka.ExchangeFeedback.Lock;
import rotp.addons.rokakaka.ExchangeFeedback.Risk;
import rotp.addons.rokakaka.ExchangeFeedback.Signal;
import rotp.core.init.ModStatusEffects;

@GameTestHolder(RokakakaAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExchangeFeedbackGameTests {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    private static final String ORIGINAL = "rokakaka_fruit";
    private static final String NEW = "new_rokakaka_fruit";

    private static final class Inbox extends ServerGamePacketListenerImpl {
        final List<Signal> cues = new ArrayList<>();
        final List<RokakakaStateSyncPayload> states = new ArrayList<>();
        final List<ClientboundLevelParticlesPacket> particles = new ArrayList<>();

        Inbox(ServerPlayer player) {
            super(player.serverLevel().getServer(), player.connection.getConnection(), player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
            player.connection = this;
        }

        @Override public void send(Packet<?> packet) {
            if (packet instanceof ClientboundCustomPayloadPacket custom) {
                if (custom.payload() instanceof Signal cue) cues.add(cue);
                if (custom.payload() instanceof RokakakaStateSyncPayload state) states.add(state);
            }
            if (packet instanceof ClientboundLevelParticlesPacket burst) particles.add(burst);
        }

        long shards() {
            return particles.stream().filter(burst -> burst.getParticle().getType() == RokakakaParticles.STONE_SHARD.get()).count();
        }

        boolean last(Lock lock) {
            return !cues.isEmpty() && cues.getLast().kind() == Kind.CONTACT
                    && cues.getLast().detail().equals(lock.name());
        }

        RokakakaStateSyncPayload state(LivingEntity entity) {
            return states.stream().filter(packet -> packet.entityId() == entity.getId())
                    .reduce((a, b) -> b).orElseThrow(() -> new AssertionError("No state for " + entity));
        }
    }

    private static ItemStack start(ServerPlayer player, String path) {
        var stack = new ItemStack(Content.item(path));
        player.setItemInHand(HAND, stack);
        stack.use(player.level(), player, HAND);
        return stack;
    }

    private static int steps(byte[] zones) {
        int sum = 0;
        for (byte zone : zones) sum += zone;
        return sum;
    }

    @GameTest(template = "empty")
    public static void originalRiskBandsDoNotRollStone(GameTestHelper h) {
        try (var scene = new Scene(h)) {
            var user = scene.user;
            var inbox = new Inbox(user);
            user.setHealth(9);
            var state = RokakakaState.get(user);
            h.assertTrue(ExchangeFeedback.risk(user) == Risk.LIGHT, "Risk below 0.60");
            user.setHealth(8);
            h.assertTrue(ExchangeFeedback.risk(user) == Risk.HEAVY, "Risk at 0.60");
            user.setHealth(13);
            user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 100));
            var held = start(user, ORIGINAL);
            h.assertTrue(inbox.cues.size() == 1 && inbox.cues.getFirst().kind() == Kind.RISK
                    && inbox.cues.getFirst().detail().equals("HEAVY") && steps(state.zoneSeverities) == 0
                    && held.getCount() == 1, "First bite must send only the risk band");
            user.stopUsingItem();
            Arrays.fill(state.zoneSeverities, 0, 6, (byte) 2);
            h.assertTrue(ExchangeFeedback.risk(user) == Risk.CRITICAL, "No non-heart zone left");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void originalRefusesZeroWeightBeforeAndAfterHold(GameTestHelper h) {
        try (var scene = new Scene(h)) {
            var user = scene.user;
            RokakakaState.get(user).disease(2);
            var held = start(user, ORIGINAL);
            h.assertTrue(!user.isUsingItem() && held.getCount() == 1, "Hereditary disease cannot pay for a bite");
            user.addEffect(new MobEffectInstance(MobEffects.POISON, 100));
            held = start(user, ORIGINAL);
            h.assertTrue(user.isUsingItem(), "Poison is curable even at full health");
            user.removeEffect(MobEffects.POISON);
            held.finishUsingItem(scene.level, user);
            h.assertTrue(held.getCount() == 1 && steps(RokakakaState.get(user).zoneSeverities) == 0,
                    "The last injury disappeared before swallowing");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void emergencyBiteKeepsTwoSteps(GameTestHelper h) {
        try (var scene = new Scene(h)) {
            var user = scene.user;
            user.setHealth(5.01F);
            var held = start(user, ORIGINAL);
            h.assertTrue(user.getUseItemRemainingTicks() == 32, "Shortened an ordinary bite");
            user.stopUsingItem();
            user.setHealth(5);
            held = start(user, ORIGINAL);
            h.assertTrue(user.getUseItemRemainingTicks() == 24, "Missed the quarter-health boundary");
            held.finishUsingItem(scene.level, user);
            h.assertTrue(held.isEmpty() && steps(RokakakaState.get(user).zoneSeverities) == 2,
                    "A rapid bite discounted the price");
            user.stopUsingItem();
            user.setHealth(19);
            user.addEffect(new MobEffectInstance(MobEffects.WITHER, 100));
            start(user, ORIGINAL);
            h.assertTrue(user.getUseItemRemainingTicks() == 24, "Wither did not enable a rapid bite");
            user.stopUsingItem();
            user.removeEffect(MobEffects.WITHER);
            user.addEffect(new MobEffectInstance(ModStatusEffects.BLEEDING, 100));
            start(user, ORIGINAL);
            h.assertTrue(user.getUseItemRemainingTicks() == 24, "Bleeding did not enable a rapid bite");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void liveContactReachesBothAndTracksSeparation(GameTestHelper h) {
        var previous = Exchange.pvpMode.get();
        var server = h.getLevel().getServer();
        boolean enabled = server.isPvpAllowed();
        try (var scene = new Scene(h)) {
            server.setPvpAllowed(true);
            Exchange.pvpMode.set(Exchange.PvpMode.ALLOW_ALL);
            var user = scene.user;
            var target = scene.player(1);
            var sender = new Inbox(user);
            var receiver = new Inbox(target);
            var held = start(user, NEW);
            h.assertTrue(sender.last(Lock.TRANSFER) && receiver.last(Lock.TRANSFER)
                    && sender.cues.getLast().targetId() == target.getId()
                    && receiver.cues.getLast().name().equals(user.getName().getString()), "Missing reciprocal hint");
            Exchange.pvpMode.set(Exchange.PvpMode.NEVER_PLAYERS);
            held.getItem().onUseTick(scene.level, user, held, 50);
            h.assertTrue(sender.last(Lock.PVP) && receiver.last(Lock.PVP), "Live PvP change missed");
            target.setPos(user.position().add(4, 0, 0));
            held.getItem().onUseTick(scene.level, user, held, 49);
            h.assertTrue(sender.last(Lock.OUT_OF_RANGE) && receiver.last(Lock.NONE)
                    && user.isUsingItem(), "Movement should release the contact only");
            user.releaseUsingItem();
            h.assertTrue(sender.last(Lock.NONE) && held.getCount() == 1, "Released use stayed locked");
        } finally {
            Exchange.pvpMode.set(previous);
            server.setPvpAllowed(enabled);
        }
        h.succeed();
    }

    // The sufferer's own view gets his flakes from the client (Presentation.flakeStart); the server's burst is for others.
    @GameTest(template = "empty")
    public static void stageFourShardsReachOnlyOtherViewers(GameTestHelper h) {
        try (var scene = new Scene(h)) {
            var sufferer = scene.user;
            var viewer = scene.player(1);
            var own = new Inbox(sufferer);
            var other = new Inbox(viewer);
            RokakakaState.get(sufferer).disease(4);
            for (int tick = 0; tick < 25; tick++) {
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(sufferer));
            }
            h.assertTrue(own.shards() == 0, "The stage four shards reached the sufferer's own view: " + own.shards());
            h.assertTrue(other.shards() >= 1, "The stage four shards did not reach another player");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void loveTrainWarnsBeforeConsumption(GameTestHelper h) {
        if (ModList.get().isLoaded("rotp_d4c")) {
            try (var scene = new Scene(h)) {
                var cow = scene.mob(EntityType.COW, 1);
                var inbox = new Inbox(scene.user);
                var held = start(scene.user, NEW);
                var love = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.parse("rotp_d4c:love_train")).orElseThrow();
                cow.addEffect(new MobEffectInstance(love, 100));
                held.getItem().onUseTick(scene.level, scene.user, held, 45);
                h.assertTrue(inbox.last(Lock.LOVE_TRAIN) && held.getCount() == 1, "No warning during the hold");
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fusionHintAndPairingCountdown(GameTestHelper h) {
        try (var scene = new FusionScene(h)) {
            var owner = scene.player(0, 1);
            var partner = scene.player(1, 1);
            h.assertTrue(Pairings.preview(owner).mode() == Lock.FUSION, "Missing Wall Eyes hint");
            scene.open(owner);
            var packet = RokakakaStateSyncPayload.of(owner);
            h.assertTrue(packet.pairingDeadline() == scene.level.getGameTime() + 40
                    && RokakakaState.get(owner).pairingTicks(owner) == 40
                    && Pairings.preview(partner).target() == owner, "Partner cannot see the paid window");
            RokakakaState.get(owner).pairingDeadlineGameTime = scene.level.getGameTime() - 1;
            scene.flush();
            h.assertTrue(RokakakaStateSyncPayload.of(owner).pairingDeadline() == -1, "Closed pairing still visible");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void ordinaryHitDoesNotCancelNewFruit(GameTestHelper h) {
        try (var scene = new FusionScene(h)) {
            var user = scene.player(0, 1);
            var wolf = scene.wolf(user, 1);
            var held = start(user, NEW);
            h.assertTrue(user.getUseItemRemainingTicks() == 60, "New fruit duration");
            user.doTick();
            h.assertTrue(user.getUseItem() == held && user.getUseItemRemainingTicks() == 59
                    && Pairings.preview(user).target() == wolf, "Missing contact before the hit");
            // The bonded wolf cannot hurt its owner. Keep it as the contact while a zombie attacks.
            var attacker = h.spawnWithNoFreeWill(EntityType.ZOMBIE, 0, 4, 2);
            try {
                float before = user.getHealth();
                h.assertTrue(attacker.isWithinMeleeAttackRange(user) && attacker.doHurtTarget(user)
                        && user.getHealth() < before && user.hurtTime > 0, "Melee hit did not land");
                user.doTick();
                h.assertTrue(user.isUsingItem() && user.getUseItem() == held && held.getCount() == 1
                        && user.getUseItemRemainingTicks() == 58 && Pairings.preview(user).target() == wolf,
                        "A hit alone broke the hold or contact");
            } finally {
                attacker.discard();
            }
            user.stopUsingItem();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void mobTransferSyncsBeforeCrack(GameTestHelper h) {
        try (var scene = new Scene(h)) {
            var inbox = new Inbox(scene.user);
            var cow = scene.mob(EntityType.COW, 1);
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            cow.setHealth(100);
            RokakakaState.get(scene.user).zoneSeverities[1] = 2;
            int[] sounds = {0};
            Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
                if (event.getSound().value() == SoundEvents.DEEPSLATE_BREAK && event.getPosition().equals(cow.position())) {
                    h.assertTrue(inbox.state(cow).zoneSeverities()[1] == 2, "Stone must arrive before the crack");
                    sounds[0]++;
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, PlayLevelSoundEvent.AtPosition.class, listener);
            try {
                scene.use(NEW);
                h.assertTrue(sounds[0] == 1 && cow.isAlive(), "Expected one crack at the recipient");
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void fedPetDisplaysItsNewStone(GameTestHelper h) {
        try (var scene = new Scene(h)) {
            var inbox = new Inbox(scene.user);
            var pet = scene.mob(EntityType.WOLF, 1);
            pet.tame(scene.user);
            pet.setHealth(2);
            scene.user.setItemInHand(HAND, new ItemStack(Content.item(ORIGINAL)));
            scene.user.interactOn(pet, HAND);
            h.assertTrue(pet.getHealth() == pet.getMaxHealth() && steps(inbox.state(pet).zoneSeverities()) > 0
                    && inbox.cues.stream().anyMatch(c -> c.kind() == Kind.ORIGINAL && c.targetId() == pet.getId()),
                    "Pet healing and stone must reach the feeder together");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stoneFeedbackDistinguishesSnapshotsFromChanges(GameTestHelper h) {
        try (var scene = new Scene(h)) {
            var source = scene.user;
            var copy = scene.mob(EntityType.COW, 1);
            var state = RokakakaState.get(source);
            state.zoneSeverities[6] = 1;
            state.heartMoving = true;
            var events = new ArrayList<ExchangeFeedback.StageChange>();
            Consumer<ExchangeFeedback.StageChange> listener = events::add;
            NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ExchangeFeedback.StageChange.class, listener);
            try {
                RokakakaStateSyncPayload.of(source).applyTo(copy);
                h.assertTrue(events.isEmpty() && RokakakaState.get(copy).heartMoving(), "Snapshot replayed a transition");
                state.zoneSeverities[2] = 2;
                state.disease(3);
                state.heartMoving = false;
                RokakakaStateSyncPayload.of(source, true).applyTo(copy);
                var synced = RokakakaState.get(copy);
                h.assertTrue(events.size() == 1 && events.getFirst().zone() == 2 && events.getFirst().after() == 2
                        && synced.diseaseStage() == 3 && !synced.heartMoving(), "Limb, disease or heart transition lost");
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void itemTooltipsAndFusionMemory(GameTestHelper h) {
        // R775: each exchange item carries its own tooltip line, keyed by the item it is drawn on
        var tooltips = new java.util.HashSet<String>();
        for (var item : BuiltInRegistries.ITEM) {
            if (!(item instanceof ExchangeItem exchange)) continue;
            var key = ((net.minecraft.network.chat.contents.TranslatableContents) ExchangeFeedback.tooltip(exchange.kind)
                    .getContents()).getKey();
            h.assertTrue(key.equals("tooltip.rotp_rokakaka." + BuiltInRegistries.ITEM.getKey(item).getPath()),
                    "The tooltip of " + BuiltInRegistries.ITEM.getKey(item) + " is " + key);
            tooltips.add(key);
        }
        h.assertTrue(tooltips.size() == ExchangeItem.Kind.values().length, "Exchange item tooltips: " + tooltips);
        try (var scene = new FusionScene(h)) {
            var owner = scene.player(0, 2);
            var pet = scene.wolf(owner, 1);
            pet.setCustomName(Component.literal("Stone"));
            scene.open(owner);
            scene.queue(owner, pet);
            scene.flush();
            var fusion = new WallEyesFusionState();
            fusion.load(WallEyesFusionState.get(owner).save());
            h.assertTrue(fusion.partnerName().orElseThrow().equals("Stone")
                    && RokakakaStateSyncPayload.of(owner).partnerName().equals("Stone"), "Missing partner");
            fusion.load(new net.minecraft.nbt.CompoundTag());
            h.assertTrue(fusion.partnerName().isEmpty(), "A legacy save invented a partner");
        }
        try (var scene = new FusionScene(h)) {
            var owner = scene.player(0, 2);
            var pet = scene.wolf(owner, 1);
            scene.open(owner);
            scene.queue(owner, pet);
            scene.flush();
            // An unnamed pet is stored as its translation key and read in each viewer's language.
            var fusion = new WallEyesFusionState();
            fusion.load(WallEyesFusionState.get(owner).save());
            var payload = RokakakaStateSyncPayload.of(owner);
            h.assertTrue(fusion.partnerComponent().orElseThrow().getContents()
                            instanceof net.minecraft.network.chat.contents.TranslatableContents key
                    && key.getKey().equals("entity.minecraft.wolf") && payload.partnerTranslated()
                    && payload.partnerName().equals("entity.minecraft.wolf"),
                    "An unnamed partner was stored in the server's language");
        }
        h.succeed();
    }
}
