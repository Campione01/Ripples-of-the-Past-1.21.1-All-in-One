package rotp.addons.rokakaka;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import rotp.addons.rokakaka.Exchange.PvpMode;

@GameTestHolder("rotp_rokakaka")
@PrefixGameTestTemplate(false)
public final class ExchangeEdgeGameTests {
    private static final String NEW = "new_rokakaka_fruit";
    private static final String SAP = "mutated_rokakaka_branch";
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    private ExchangeEdgeGameTests() {}

    static final class Scene implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final List<Entity> entities = new ArrayList<>();
        final List<EmbeddedChannel> channels = new ArrayList<>();
        final ServerPlayer user;
        final List<String> signals = new ArrayList<>();

        Scene(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            user = player(0);
        }

        ServerPlayer player(double offset) {
            UUID id = UUID.randomUUID();
            GameProfile profile = new GameProfile(id, "rok" + id.toString().substring(0, 8));
            ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
            Connection connection = new Connection(PacketFlow.SERVERBOUND);
            channels.add(new EmbeddedChannel(connection));
            NetworkRegistry.configureMockConnection(connection);
            new ServerGamePacketListenerImpl(level.getServer(), connection, player, CommonListenerCookie.createInitial(profile, false)) {
                @Override public void send(Packet<?> packet) { hear(player, packet); }
                @Override public void send(Packet<?> packet, PacketSendListener listener) { hear(player, packet); }
            };
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 2, 1.5));
            player.moveTo(at.x + offset, at.y, at.z, 0, 0);
            player.setNoGravity(true);
            level.addNewPlayer(player);
            entities.add(player);
            player.setGameMode(GameType.SURVIVAL);
            return player;
        }

        private void hear(ServerPlayer player, Packet<?> packet) {
            if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof ExchangeFeedback.Signal signal) {
                signals.add(player.getId() + ":" + signal.kind() + ":" + signal.sourceId());
            }
        }

        boolean heard(ExchangeFeedback.Kind kind, ServerPlayer player) {
            return signals.contains(player.getId() + ":" + kind + ":" + player.getId());
        }

        <T extends Mob> T mob(EntityType<T> type, double offset) {
            T mob = type.create(level);
            mob.setNoAi(true);
            mob.setNoGravity(true);
            mob.setPersistenceRequired();
            mob.setPos(user.getX() + offset, user.getY(), user.getZ());
            helper.assertTrue(level.addFreshEntity(mob), "Could not add " + type);
            entities.add(mob);
            return mob;
        }

        ItemStack use(String path) {
            ItemStack stack = new ItemStack(Content.item(path));
            user.setItemInHand(HAND, stack);
            stack.use(level, user, HAND);
            helper.assertTrue(user.isUsingItem(), "Could not begin " + path);
            user.setItemInHand(HAND, stack.finishUsingItem(level, user));
            user.stopUsingItem();
            Pairings.flush(level.getServer());
            return user.getMainHandItem();
        }

        @Override public void close() {
            for (Entity entity : entities.reversed()) {
                if (entity instanceof ServerPlayer player) level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                else entity.discard();
            }
            channels.forEach(EmbeddedChannel::finishAndReleaseAll);
        }
    }

    @GameTest(template = "empty")
    public static void contactFailsAt1_5Gap(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            var cow = s.mob(EntityType.COW, 1);
            double edge = s.user.getBoundingBox().maxX + cow.getBbWidth() / 2;
            cow.setPos(edge + 1.3, s.user.getY(), s.user.getZ());
            h.assertTrue(Exchange.contact(s.user, cow), "A gap of 1.3 should count");
            cow.setPos(edge + 1.4, s.user.getY(), s.user.getZ());
            h.assertTrue(Exchange.contact(s.user, cow), "The 1.4 limit is inclusive");
            // Reproduce the far-coordinate rounding even when the server chooses a different test origin.
            double farEdge = -12_382_216.0;
            double gap = (farEdge + 1.4) - farEdge;
            h.assertTrue(Exchange.withinContactGap(gap * gap), "The boundary moved at a distant world coordinate");
            cow.setPos(edge + 1.5, s.user.getY(), s.user.getZ());
            h.assertTrue(!Exchange.contact(s.user, cow), "A gap of 1.5 should fail");
            cow.setPos(edge + 1, s.user.getBoundingBox().maxY + 1, s.user.getZ());
            h.assertTrue(!Exchange.contact(s.user, cow), "The vertical and horizontal gaps must combine");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void bossLikeTargetRefused(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            for (var type : List.of(EntityType.WARDEN, EntityType.ELDER_GUARDIAN)) {
                var boss = s.mob(type, 1);
                boss.setCustomName(net.minecraft.network.chat.Component.literal("living boss"));
                h.assertTrue(!Exchange.eligible(boss) && s.use(NEW).getCount() == 1, "Boss accepted " + type);
                boss.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void loveTrainRefusesWithoutConsuming(GameTestHelper h) {
        if (ModList.get().isLoaded("rotp_d4c")) {
            var love = BuiltInRegistries.MOB_EFFECT.getHolder(ResourceLocation.parse("rotp_d4c:love_train")).orElseThrow();
            try (Scene s = new Scene(h)) {
                var cow = s.mob(EntityType.COW, 1);
                cow.addEffect(new MobEffectInstance(love, 100));
                h.assertTrue(cow.hasEffect(love), "Love Train was not applied");
                s.user.setHealth(10);
                h.assertTrue(s.use(NEW).getCount() == 1 && s.user.getHealth() == 10 && cow.isAlive(),
                        "Love Train did not preserve the fruit and both parties");
                for (String name : List.of("summoned_player", "annihilation_clone", "annihilation_player_clone")) {
                    var clone = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse("rotp_d4c:" + name)).orElseThrow();
                    h.assertTrue(clone.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE,
                            RokakakaAddon.id("exchange_ineligible"))), "Untagged clone " + name);
                    if (clone.create(s.level) instanceof net.minecraft.world.entity.LivingEntity entity) {
                        entity.setCustomName(net.minecraft.network.chat.Component.literal("living clone"));
                        h.assertTrue(!Exchange.eligible(entity), "Named clone accepted " + name);
                    }
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void row1OneWayAndRefusals(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            s.user.setHealth(8);
            var state = RokakakaState.get(s.user);
            state.zoneSeverities[1] = 1;
            h.assertTrue(s.use(NEW).getCount() == 1 && state.lastUseGameTime == -1, "No contact still charged the eater");
            var first = s.mob(EntityType.COW, 1);
            var second = s.mob(EntityType.COW, -1);
            first.setPos(s.user.position());
            second.setPos(s.user.position());
            var chosen = first.getUUID().compareTo(second.getUUID()) < 0 ? first : second;
            var other = first == chosen ? second : first;
            h.assertTrue(s.use(NEW).isEmpty() && s.user.getHealth() == s.user.getMaxHealth(), "Successful finish failed");
            h.assertTrue(RokakakaState.get(chosen).zoneSeverities[1] == 1 && state.zoneSeverities[1] == 0
                    && other.getHealth() == other.getMaxHealth(), "Tie did not choose the lower UUID exactly once");
            h.assertTrue(state.exchangeCooldownDeadlineGameTime == s.level.getGameTime() + 600
                    && state.lastUseGameTime == s.level.getGameTime(), "Wrong cooldown or last use");
            ItemStack next = new ItemStack(Content.item(NEW));
            s.user.setItemInHand(HAND, next);
            next.use(s.level, s.user, HAND);
            h.assertTrue(!s.user.isUsingItem() && next.getCount() == 1, "Cooldown let a new use start");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void eligibilityGRefusesSecondFruit(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            ItemStack fruit = new ItemStack(Content.item(NEW));
            s.user.setItemInHand(HAND, fruit);
            RokakakaState.get(s.user).pairingDeadlineGameTime = s.level.getGameTime() + 40;
            fruit.use(s.level, s.user, HAND);
            h.assertTrue(!s.user.isUsingItem() && fruit.getCount() == 1, "Open pairing allowed another use");
            var wolf = s.mob(EntityType.WOLF, 1);
            wolf.tame(s.user);
            s.level.setBlockAndUpdate(s.user.getBlockPosBelowThatAffectsMyMovement(),
                    Plants.bless(Content.block("wall_eyes_soil").defaultBlockState()));
            s.level.setBlockAndUpdate(wolf.getBlockPosBelowThatAffectsMyMovement(),
                    Plants.bless(Content.block("wall_eyes_soil").defaultBlockState()));
            RokakakaState.get(wolf).pairingDeadlineGameTime = s.level.getGameTime() + 40;
            var feed = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(s.user, HAND, wolf);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(feed);
            h.assertTrue(!feed.isCanceled() && fruit.getCount() == 1, "Pending pet accepted a second fruit");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void branch2MobDamageFormula(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            var cow = s.mob(EntityType.COW, 1);
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(150);
            cow.setHealth(150);
            var state = RokakakaState.get(s.user);
            state.zoneSeverities[2] = 2;
            state.zoneSeverities[4] = 1;
            state.disease(1);
            s.user.setHealth(18);
            s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 300));
            h.assertTrue(Exchange.transfer(s.user, cow) && cow.getHealth() == 108 && cow.getLastHurtByMob() == s.user,
                    "Expected 12 + 10 * 3 damage credited to eater");
            var to = RokakakaState.get(cow);
            h.assertTrue(to.zoneSeverities[2] == 2 && to.zoneSeverities[4] == 1 && to.rockDiseaseStage == 1
                    && state.rockDiseaseStage == 0 && !cow.hasEffect(MobEffects.WEAKNESS)
                    && !s.user.hasEffect(MobEffects.WEAKNESS), "Mob transfer lost stone or used potion penalties");
            cow.invulnerableTime = 0;
            state.disease(3);
            h.assertTrue(Exchange.transfer(s.user, cow) && cow.getHealth() == 8, "Stage 3 did not deal 100");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void overflowRollsSecondZone(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            var cow = s.mob(EntityType.COW, 1);
            var zones = RokakakaState.get(cow).zoneSeverities;
            Arrays.fill(zones, (byte) 2);
            zones[1] = zones[5] = 1;
            cow.setHealth(1);
            Exchange.original(cow);
            h.assertTrue(zones[1] == 2 && zones[5] == 2, "Second severity point vanished");
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(30);
            cow.setHealth(30);
            Exchange.original(cow);
            h.assertTrue(cow.getHealth() == 20, "Fully petrified recipient avoided immediate damage");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void sapTakesDiseaseBeforeWorstZone(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            var from = RokakakaState.get(s.user);
            from.disease(1);
            ItemStack branch = new ItemStack(Content.item(SAP));
            s.user.setItemInHand(HAND, branch);
            branch.use(s.level, s.user, HAND);
            h.assertTrue(!s.user.isUsingItem() && branch.getCount() == 1 && from.rockDiseaseStage == 1,
                    "Sap could start without contact");
            var cow = s.mob(EntityType.COW, 1);
            cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            cow.setHealth(100);
            var to = RokakakaState.get(cow);
            from.zoneSeverities[1] = from.zoneSeverities[6] = 2;
            s.user.setHealth(8);
            h.assertTrue(s.use(SAP).is(Items.STICK) && from.rockDiseaseStage == 0 && to.rockDiseaseStage == 1
                    && from.zoneSeverities[6] == 2 && to.zoneSeverities[6] == 0, "Sap did not isolate disease");
            from.exchangeCooldownDeadlineGameTime = 0;
            h.assertTrue(s.use(SAP).is(Items.STICK) && s.user.getHealth() == 14
                    && from.zoneSeverities[6] == 0 && from.zoneSeverities[1] == 2 && to.zoneSeverities[6] == 2,
                    "Sap did not choose the heart or restore half the missing health");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void serumHasItsOwnCureListAndDoseLimit(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            s.user.setHealth(3);
            s.user.addEffect(new MobEffectInstance(MobEffects.POISON, 500));
            s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 500));
            var state = RokakakaState.get(s.user);
            h.assertTrue(s.use("rokakaka_6251_vial").is(Items.GLASS_BOTTLE) && s.user.getHealth() == 15
                    && !s.user.hasEffect(MobEffects.POISON) && s.user.hasEffect(MobEffects.WEAKNESS)
                    && s.user.hasEffect(MobEffects.CONFUSION), "Serum dose or bottle incorrect");
            h.assertTrue(state.tempLimbZone >= 0 && state.tempLimbZone < 4 && state.tempLimbRemainingOnlineTicks == 6000
                    && state.neuroPetrification == 1, "Serum did not track a temporary limb and a brain stack");
            state.neuroPetrification = 5;
            s.user.removeEffect(MobEffects.CONFUSION);
            s.use("rokakaka_6251_vial");
            h.assertTrue(!s.user.hasEffect(MobEffects.CONFUSION) && state.neuroPetrification == 5,
                    "Late dose exceeded the stack cap or applied immediate nausea");
        }
        h.succeed();
    }

    // A 60-tick hold shows a ripple every fifth tick (12) and dust on the other fourth ticks (12).
    @GameTest(template = "empty")
    public static void contactRipplesEveryFifthTick(GameTestHelper h) {
        int ripples = 0;
        int flakes = 0;
        for (int remaining = 60; remaining > 0; remaining--) {
            var cue = Exchange.contactCue(remaining);
            if (cue == Exchange.ContactCue.RIPPLE) ripples++;
            else if (cue == Exchange.ContactCue.FLAKE) flakes++;
        }
        h.assertTrue(ripples == 12 && flakes == 12, "Expected 12 ripples and 12 flakes, got " + ripples + "/" + flakes);
        h.succeed();
    }

    // Feeding an Original fruit to an unhurt mob would only petrify it. It is refused and nothing is spent.
    @GameTest(template = "empty")
    public static void aHealthyMobIsNotFedTheOriginalFruit(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            var cow = s.mob(EntityType.COW, 1);
            ItemStack fruit = new ItemStack(Content.item("rokakaka_fruit"));
            s.user.setItemInHand(HAND, fruit);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                    new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(s.user, HAND, cow));
            h.assertTrue(fruit.getCount() == 1 && RokakakaState.peek(cow) == null, "A healthy mob was fed and petrified");
            cow.setHealth(cow.getMaxHealth() / 2);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                    new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(s.user, HAND, cow));
            h.assertTrue(fruit.isEmpty() && cow.getHealth() == cow.getMaxHealth(), "A hurt mob was not fed");
        }
        h.succeed();
    }

    // The client starts its predicted use before the server decides. A refusal tells it to stop; a vial shows its cue.
    @GameTest(template = "empty")
    public static void aRefusedUseStopsTheClientAndAVialShowsItsCue(GameTestHelper h) {
        try (Scene s = new Scene(h)) {
            s.signals.clear();
            ItemStack sap = new ItemStack(Content.item(SAP));
            s.user.setItemInHand(HAND, sap);
            sap.use(s.level, s.user, HAND);
            h.assertTrue(!s.user.isUsingItem() && s.heard(ExchangeFeedback.Kind.REFUSED, s.user),
                    "A refused use did not tell the client to stop");
            s.signals.clear();
            s.user.setHealth(5);
            s.use("rokakaka_6251_vial");
            h.assertTrue(s.heard(ExchangeFeedback.Kind.ORIGINAL, s.user) && !s.heard(ExchangeFeedback.Kind.REFUSED, s.user),
                    "The vial did not send its healing and cracking cue");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pvpModeAllowAll(GameTestHelper h) {
        pvp(h, PvpMode.ALLOW_ALL);
    }

    @GameTest(template = "empty")
    public static void pvpModeHostileOnly(GameTestHelper h) {
        pvp(h, PvpMode.HOSTILE_ONLY);
    }

    @GameTest(template = "empty")
    public static void pvpModeNeverPlayers(GameTestHelper h) {
        pvp(h, PvpMode.NEVER_PLAYERS);
    }

    private static void pvp(GameTestHelper h, PvpMode mode) {
        var server = h.getLevel().getServer();
        boolean enabled = server.isPvpAllowed();
        PvpMode previous = Exchange.pvpMode.get();
        try (Scene s = new Scene(h)) {
            ServerPlayer target = s.player(1);
            Exchange.pvpMode.set(mode);
            server.setPvpAllowed(true);
            s.user.setHealth(5);
            var from = RokakakaState.get(s.user);
            from.zoneSeverities[3] = 1;
            if (mode == PvpMode.HOSTILE_ONLY) {
                h.assertTrue(!Exchange.transfer(s.user, target), "A peaceful player was targeted");
                s.user.setLastHurtByMob(target);
                h.assertTrue(Exchange.transfer(s.user, target), "Could not retaliate");
            }
            else if (mode == PvpMode.NEVER_PLAYERS) {
                s.user.setLastHurtByMob(target);
                h.assertTrue(!Exchange.transfer(s.user, target) && from.zoneSeverities[3] == 1
                        && s.user.getHealth() == 5, "Never-players allowed retaliation");
            }
            else {
                server.setPvpAllowed(false);
                h.assertTrue(!Exchange.transfer(s.user, target), "Server PvP disabled but transfer succeeded");
                server.setPvpAllowed(true);
                var scoreboard = s.level.getScoreboard();
                var team = scoreboard.addPlayerTeam(s.user.getScoreboardName());
                try {
                    team.setAllowFriendlyFire(false);
                    scoreboard.addPlayerToTeam(s.user.getScoreboardName(), team);
                    scoreboard.addPlayerToTeam(target.getScoreboardName(), team);
                    h.assertTrue(!Exchange.transfer(s.user, target), "Team protection ignored");
                }
                finally {
                    scoreboard.removePlayerTeam(team);
                }
                for (int tick = 0; tick < 61; tick++) target.tick();
                target.setHealth(10);
                var to = RokakakaState.get(target);
                from.disease(1);
                from.neuroPetrification = 3;
                to.neuroPetrification = 4;
                to.zoneSeverities[3] = 2;
                from.zoneSeverities[4] = 1;
                s.user.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 2000, 1));
                s.user.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 2000));
                h.assertTrue(Exchange.transfer(s.user, target) && target.getHealth() == 1
                        && s.user.getHealth() == s.user.getMaxHealth(), "PvP health cap or healing failed");
                h.assertTrue(to.rockDiseaseStage == 2 && to.neuroPetrification == 5 && to.zoneSeverities[3] == 2
                        && to.zoneSeverities[4] == 1 && from.neuroPetrification == 0 && from.rockDiseaseStage == 0,
                        "Player transfer did not merge the conditions");
                var weakness = target.getEffect(MobEffects.WEAKNESS);
                h.assertTrue(weakness != null && weakness.getDuration() == 1200 && weakness.getAmplifier() == 1
                        && !s.user.hasEffect(MobEffects.WEAKNESS) && s.user.hasEffect(MobEffects.MOVEMENT_SPEED),
                        "Wrong harmful effect, duration or amplifier");
            }
        }
        finally {
            Exchange.pvpMode.set(previous);
            server.setPvpAllowed(enabled);
        }
        h.succeed();
    }

    // The fresh zone a clean eater rolls onto a fully petrified player overflows into damage. It obeys the same cap.
    @GameTest(template = "empty")
    public static void aCleanEaterCannotKillAFullyPetrifiedPlayer(GameTestHelper h) {
        var server = h.getLevel().getServer();
        boolean enabled = server.isPvpAllowed();
        PvpMode previous = Exchange.pvpMode.get();
        try (Scene s = new Scene(h)) {
            ServerPlayer target = s.player(1);
            Exchange.pvpMode.set(PvpMode.ALLOW_ALL);
            server.setPvpAllowed(true);
            for (int tick = 0; tick < 61; tick++) target.tick();
            Arrays.fill(RokakakaState.get(target).zoneSeverities, (byte) 2);
            target.setHealth(5);
            s.user.setHealth(4);
            h.assertTrue(Exchange.transfer(s.user, target), "The exchange was refused");
            h.assertTrue(target.isAlive() && target.getHealth() == 1 && s.user.getHealth() == s.user.getMaxHealth(),
                    "The overflow went past the nonlethal cap: " + target.getHealth());

            // a body of half the size loses twice the health to the same damage
            ServerPlayer small = s.player(-1);
            for (int tick = 0; tick < 61; tick++) small.tick();
            small.getAttribute(Attributes.SCALE).setBaseValue(0.5);
            small.setHealth(5);
            s.user.setHealth(4);
            h.assertTrue(Exchange.transfer(s.user, small), "The exchange with a small player was refused");
            h.assertTrue(small.isAlive() && small.getHealth() == 1,
                    "The exchange left a small player " + small.getHealth() + " health");
        }
        finally {
            Exchange.pvpMode.set(previous);
            server.setPvpAllowed(enabled);
        }
        h.succeed();
    }
}
