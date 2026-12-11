package rotp.addons.whitesnake.api;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import rotp.addons.whitesnake.WhitesnakeAddon;
import rotp.addons.whitesnake.ability.WhitesnakeDiscShowAction;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Kind;
import rotp.addons.whitesnake.api.WhitesnakeDiscShows.Outcome;
import rotp.core.core.JojoRegistries;
import rotp.core.network.s2c.StandEntitySoundPacket;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.entityaction.LivingComponentAction;
import rotp.core.powersystem.entityaction.netcode.SyncType;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.EntityStandType;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.type.StandType;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/**
 * WhitesnakeDiscShows (R773, for RotP Maid in Heaven): a mob's Whitesnake plays its disc action toward a given target
 * with Whitesnake's own approach, voice line and perform sound, fires at the end of its windup, moves nothing itself,
 * and ends early on Whitesnake's own rules. The user is a pig (a mob, as a maid is); the target a mock player that
 * records what reaches it, or another pig.
 */
@GameTestHolder(WhitesnakeAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WhitesnakeDiscShowsGameTests {
    private static final String TEMPLATES = "rotp_ws_memory";
    private static final String BATCH = "rotp_whitesnake_disc_shows";
    private static final Vec3 USER_AT = new Vec3(0.5D, 2.0D, 0.5D);
    private static final Vec3 TARGET_AT = new Vec3(0.5D, 2.0D, 3.5D);
    private static final ResourceLocation STAR_PLATINUM =
            ResourceLocation.fromNamespaceAndPath("jojo_ripples", "star_platinum");

    private WhitesnakeDiscShowsGameTests() {}

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 80)
    public static void aShowFiresAtTheEndOfItsWindupWithWhitesnakesOwnVoiceAndSound(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> {
            Recorder owner = recorder(helper, "ws-show-owner", TARGET_AT);
            try {
                Pig user = pig(helper, USER_AT);
                StandEntity stand = whitesnake(helper, user);
                StandPower power = StandPower.get(user);
                float stamina = power.getStamina();
                // the summon's own shout came before
                int voicesBefore = voiceLines(owner, user);
                List<Outcome> outcomes = new ArrayList<>();
                helper.assertTrue(WhitesnakeDiscShows.play(stand, owner, Kind.TAKE, 6, outcomes::add),
                        "The show did not start");
                helper.assertTrue(WhitesnakeDiscShows.isPlaying(stand)
                                && LivingComponentAction.getCurEntityAction(stand, PowerClass.STAND)
                                        instanceof WhitesnakeDiscShowAction,
                        "The Stand does not run the show");
                helper.assertTrue(!WhitesnakeDiscShows.play(stand, owner, Kind.TAKE, 6, outcomes::add),
                        "A second show started on a Stand that runs one");
                helper.assertTrue(voiceLines(owner, user) == voicesBefore + 1
                                && lastVoiceLineIs(owner, user, WhitesnakeAddon.PUCCI_REMOVE_DISK.value()),
                        "Whitesnake's voice line was not said once as the show started: "
                                + (voiceLines(owner, user) - voicesBefore));
                helper.assertTrue(standBefore(stand, owner),
                        "The Stand did not step before its target: " + stand.position().distanceTo(owner.position()));
                helper.runAfterDelay(3, () -> helper.assertTrue(outcomes.isEmpty(),
                        "The show answered before its windup ended: " + outcomes));
                helper.runAfterDelay(14, () -> {
                    try {
                        helper.assertTrue(outcomes.equals(List.of(Outcome.PERFORMED)),
                                "The show did not perform exactly once: " + outcomes);
                        helper.assertTrue(owner.standSounds(stand) == 1,
                                "The perform sound did not play once: " + owner.standSounds(stand));
                        helper.assertTrue(!WhitesnakeDiscShows.isPlaying(stand),
                                "The show still runs after its perform");
                        helper.assertTrue(StandPower.get(owner) == null || !StandPower.get(owner).hasPower(),
                                "The show moved a Stand by itself");
                        helper.assertTrue(power.getAbilityCooldown(WhitesnakeDiscShows.ABILITY) == 0
                                        && power.getAbilityCooldown("removing_the_memory_disk") == 0
                                        && power.getStamina() >= stamina,
                                "The show set a cooldown or took stamina");
                        helper.succeed();
                    }
                    finally {
                        cleanUp(owner, user);
                    }
                });
            }
            catch (RuntimeException | Error failure) {
                owner.connection.disconnect(Component.literal("show test failed"));
                throw failure;
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 80)
    public static void aShowEndsWhenItsTargetLeavesWhitesnakesRange(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> {
            Pig user = pig(helper, USER_AT);
            Pig target = pig(helper, TARGET_AT);
            StandEntity stand = whitesnake(helper, user);
            List<Outcome> outcomes = new ArrayList<>();
            helper.assertTrue(WhitesnakeDiscShows.play(stand, target, Kind.TAKE, 10, outcomes::add),
                    "The show did not start");
            helper.runAfterDelay(2, () -> {
                Vec3 far = helper.absoluteVec(new Vec3(0.5D, 2.0D, 30.5D));
                target.setPos(far.x, far.y, far.z);
            });
            helper.runAfterDelay(16, () -> {
                helper.assertTrue(outcomes.equals(List.of(Outcome.CANCELLED)),
                        "A target that left the range did not cancel the show once: " + outcomes);
                helper.assertTrue(!WhitesnakeDiscShows.isPlaying(stand), "The cancelled show still runs");
                cleanUp(null, user);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 80)
    public static void aShowEndsWhenItsUserIsHitByAnEntity(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> {
            Pig user = pig(helper, USER_AT);
            Pig target = pig(helper, TARGET_AT);
            Pig attacker = pig(helper, new Vec3(1.5D, 2.0D, 0.5D));
            StandEntity stand = whitesnake(helper, user);
            List<Outcome> outcomes = new ArrayList<>();
            helper.assertTrue(WhitesnakeDiscShows.play(stand, target, Kind.TAKE, 10, outcomes::add),
                    "The show did not start");
            helper.runAfterDelay(2, () -> {
                // a hit just before (the summon) would make this one bounce off the hurt cooldown
                user.invulnerableTime = 0;
                float health = user.getHealth();
                boolean hit = user.hurt(helper.getLevel().damageSources().mobAttack(attacker), 1.0F);
                helper.assertTrue(hit && user.getHealth() < health,
                        "Fixture: the hit did not land (" + hit + ", " + health + " -> " + user.getHealth() + ")");
            });
            helper.runAfterDelay(16, () -> {
                helper.assertTrue(outcomes.equals(List.of(Outcome.CANCELLED)),
                        "A hit by an entity did not cancel the show once: " + outcomes);
                cleanUp(null, user);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 80)
    public static void aHitWithoutAnAttackerLeavesTheShowAsWhitesnakesHoldIs(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> {
            Pig user = pig(helper, USER_AT);
            Pig target = pig(helper, TARGET_AT);
            StandEntity stand = whitesnake(helper, user);
            List<Outcome> outcomes = new ArrayList<>();
            helper.assertTrue(WhitesnakeDiscShows.play(stand, target, Kind.TAKE, 10, outcomes::add),
                    "The show did not start");
            helper.runAfterDelay(2, () -> user.hurt(helper.getLevel().damageSources().generic(), 1.0F));
            helper.runAfterDelay(16, () -> {
                helper.assertTrue(outcomes.equals(List.of(Outcome.PERFORMED)),
                        "A hit with no attacker changed the show: " + outcomes);
                cleanUp(null, user);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 80)
    public static void aShowEndsWhenItsStandIsPutAway(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> {
            Pig user = pig(helper, USER_AT);
            Pig target = pig(helper, TARGET_AT);
            StandEntity stand = whitesnake(helper, user);
            List<Outcome> outcomes = new ArrayList<>();
            helper.assertTrue(WhitesnakeDiscShows.play(stand, target, Kind.GIVE, 10, outcomes::add),
                    "The show did not start");
            helper.runAfterDelay(2, () -> {
                StandPower power = StandPower.get(user);
                power.getPowerType().forceUnsummon(user, power);
            });
            helper.runAfterDelay(16, () -> {
                helper.assertTrue(outcomes.equals(List.of(Outcome.CANCELLED)),
                        "Putting the Stand away did not cancel the show once: " + outcomes);
                helper.assertTrue(!WhitesnakeDiscShows.isPlaying(stand), "The show of a Stand put away still runs");
                user.discard();
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 80)
    public static void aShowEndsWhenItsStandLeavesTheLevel(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> {
            Pig user = pig(helper, USER_AT);
            Pig target = pig(helper, TARGET_AT);
            StandEntity stand = whitesnake(helper, user);
            List<Outcome> outcomes = new ArrayList<>();
            helper.assertTrue(WhitesnakeDiscShows.play(stand, target, Kind.TAKE, 10, outcomes::add),
                    "The show did not start");
            helper.runAfterDelay(2, stand::discard);
            helper.runAfterDelay(16, () -> {
                helper.assertTrue(outcomes.equals(List.of(Outcome.CANCELLED)),
                        "A Stand gone from the level did not cancel its show once: " + outcomes);
                helper.assertTrue(!WhitesnakeDiscShows.isPlaying(stand), "The show of a removed Stand still runs");
                cleanUp(null, user);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 80)
    public static void aShowEndsWhenAnotherActionTakesItsPlace(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> {
            Pig user = pig(helper, USER_AT);
            Pig target = pig(helper, TARGET_AT);
            StandEntity stand = whitesnake(helper, user);
            List<Outcome> outcomes = new ArrayList<>();
            helper.assertTrue(WhitesnakeDiscShows.play(stand, target, Kind.TAKE, 10, outcomes::add),
                    "The show did not start");
            helper.runAfterDelay(2, () -> LivingComponentAction.getComponent(stand, PowerClass.STAND)
                    .setAction(null, user, SyncType.TRACKING_AND_SELF));
            helper.runAfterDelay(16, () -> {
                helper.assertTrue(outcomes.equals(List.of(Outcome.CANCELLED)),
                        "A show its Stand left for no action did not cancel once: " + outcomes);
                helper.assertTrue(!WhitesnakeDiscShows.isPlaying(stand), "The replaced show still runs");
                cleanUp(null, user);
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 60)
    public static void aShowNeedsWhitesnakesDiscActionAndATargetInRange(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> {
            Pig other = pig(helper, USER_AT);
            Pig near = pig(helper, TARGET_AT);
            Pig far = pig(helper, new Vec3(0.5D, 2.0D, 26.5D));
            StandType starPlatinum = JojoRegistries.DEFAULT_STANDS_REG.get(STAR_PLATINUM);
            helper.assertTrue(starPlatinum instanceof EntityStandType, "Fixture: no Star Platinum");
            StandPower otherPower = PowerClass.STAND.attachGet(other);
            otherPower.setStand(starPlatinum);
            otherPower.skipProgression();
            helper.assertTrue(((EntityStandType) starPlatinum).summon(other, otherPower)
                            && otherPower.getSummonedStandEntity() != null,
                    "Fixture: Star Platinum did not come out");
            List<Outcome> outcomes = new ArrayList<>();
            StandEntity platinum = otherPower.getSummonedStandEntity();
            helper.assertTrue(!WhitesnakeDiscShows.canPlay(platinum)
                            && !WhitesnakeDiscShows.play(platinum, near, Kind.TAKE, 5, outcomes::add),
                    "A Stand without Whitesnake's disc action played the show");

            Pig user = pig(helper, new Vec3(0.5D, 2.0D, 1.5D));
            StandEntity stand = whitesnake(helper, user);
            helper.assertTrue(WhitesnakeDiscShows.canPlay(stand), "Whitesnake could not play the show");
            helper.assertTrue(!WhitesnakeDiscShows.inRange(user, far)
                            && !WhitesnakeDiscShows.play(stand, far, Kind.TAKE, 5, outcomes::add),
                    "The show started toward a target out of Whitesnake's range");
            helper.assertTrue(outcomes.isEmpty() && !WhitesnakeDiscShows.isPlaying(stand),
                    "A refused show answered or runs: " + outcomes);
            cleanUp(null, user);
            otherPower.getPowerType().forceUnsummon(other, otherPower);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = TEMPLATES, batch = BATCH, timeoutTicks = 80)
    public static void aShowCanFaceItsOwnUser(GameTestHelper helper) {
        whenEntitiesTick(helper, () -> {
            Pig user = pig(helper, USER_AT);
            StandEntity stand = whitesnake(helper, user);
            List<Outcome> outcomes = new ArrayList<>();
            helper.assertTrue(WhitesnakeDiscShows.play(stand, user, Kind.GIVE, 4, outcomes::add),
                    "The show toward its own user did not start");
            Vec3 at = stand.position();
            double away = at.distanceTo(user.position());
            helper.assertTrue(Double.isFinite(at.x) && Double.isFinite(at.z) && away > 0.5D && away < 1.5D,
                    "The Stand did not stand before its own user: " + at + " from " + user.position());
            helper.runAfterDelay(12, () -> {
                helper.assertTrue(outcomes.equals(List.of(Outcome.PERFORMED)),
                        "The show toward its own user did not perform once: " + outcomes);
                cleanUp(null, user);
                helper.succeed();
            });
        });
    }

    private static boolean standBefore(StandEntity stand, LivingEntity target) {
        double away = stand.position().distanceTo(target.position());
        return away > 0.5D && away < 1.5D;
    }

    private static Pig pig(GameTestHelper helper, Vec3 relative) {
        Pig pig = helper.spawn(EntityType.PIG, relative);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        return pig;
    }

    private static StandEntity whitesnake(GameTestHelper helper, LivingEntity user) {
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(WhitesnakeAddon.WHITESNAKE.get());
        power.skipProgression();
        helper.assertTrue(WhitesnakeAddon.WHITESNAKE.get().summon(user, power)
                        && power.getSummonedStandEntity() != null,
                "Fixture: Whitesnake did not come out");
        StandEntity stand = power.getSummonedStandEntity();
        stand.setPos(user.position());
        // the summon fade-in holds a Stand's perform back; the timings below are the show's own
        stand.summonLockTicks = 0;
        return stand;
    }

    private static void cleanUp(ServerPlayer player, LivingEntity user) {
        StandPower power = StandPower.get(user);
        if (power != null && power.hasPower() && power.isSummoned()) {
            power.getPowerType().forceUnsummon(user, power);
        }
        user.discard();
        if (player != null) {
            player.connection.disconnect(Component.literal("Whitesnake show test complete"));
        }
    }

    private static int voiceLines(Recorder listener, LivingEntity speaker) {
        int count = 0;
        for (Packet<?> packet : List.copyOf(listener.sent)) {
            if (packet instanceof ClientboundSoundEntityPacket sound && sound.getId() == speaker.getId()
                    && sound.getSource() == SoundSource.VOICE) {
                count++;
            }
        }
        return count;
    }

    private static boolean lastVoiceLineIs(Recorder listener, LivingEntity speaker, SoundEvent line) {
        ClientboundSoundEntityPacket last = null;
        for (Packet<?> packet : List.copyOf(listener.sent)) {
            if (packet instanceof ClientboundSoundEntityPacket sound && sound.getId() == speaker.getId()
                    && sound.getSource() == SoundSource.VOICE) {
                last = sound;
            }
        }
        return last != null && last.getSound().value().getLocation().equals(line.getLocation());
    }

    // As the stamina tests wait: the framework starts a test once the structure's chunk is loaded, not ticking.
    private static void whenEntitiesTick(GameTestHelper helper, Runnable rows) {
        int[] waited = {0};
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (done[0]) {
                return;
            }
            waited[0]++;
            helper.assertTrue(waited[0] < 30, "Setup: the test column's chunk never ticked entities");
            if (waited[0] < 2 || !helper.getLevel().isPositionEntityTicking(helper.absolutePos(new BlockPos(0, 2, 0)))) {
                return;
            }
            done[0] = true;
            rows.run();
        });
    }

    private static Recorder recorder(GameTestHelper helper, String name, Vec3 relative) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        Recorder player = new Recorder(helper.getLevel(), profile, cookie);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(relative));
        player.listen(connection, cookie);
        return player;
    }

    // A mock player that is not ticked: its tracking is moved to where it stands and the chunks around it count as
    // sent, so it tracks the pig and its Stand and their sound packets reach it.
    private static final class Recorder extends ServerPlayer {
        private final List<Packet<?>> sent = new ArrayList<>();

        private Recorder(ServerLevel level, GameProfile profile, CommonListenerCookie cookie) {
            super(level.getServer(), level, profile, cookie.clientInformation());
        }

        private void listen(Connection connection, CommonListenerCookie cookie) {
            new Recording(this, connection, cookie);
            serverLevel().getChunkSource().move(this);
            ChunkPos home = chunkPosition();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    this.connection.chunkSender.dropChunk(this, new ChunkPos(home.x + dx, home.z + dz));
                }
            }
        }

        private int standSounds(StandEntity stand) {
            int count = 0;
            for (Packet<?> packet : List.copyOf(sent)) {
                if (packet instanceof ClientboundCustomPayloadPacket custom
                        && custom.payload() instanceof StandEntitySoundPacket sound
                        && sound.entityId() == stand.getId()
                        && sound.sound().value() == WhitesnakeAddon.WHITESNAKE_REMOVE_DISC.get()) {
                    count++;
                }
            }
            return count;
        }
    }

    private static final class Recording extends ServerGamePacketListenerImpl {
        private final Recorder recorder;

        private Recording(Recorder player, Connection connection, CommonListenerCookie cookie) {
            super(player.getServer(), connection, player, cookie);
            this.recorder = player;
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {
            if (recorder != null) {
                recorder.sent.add(packet);
            }
            super.send(packet, listener);
        }
    }
}
