package rotp.addons.twoh.overwrite;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohTestIsolation;
import rotp.addons.twoh.overwrite.OverwriteStates.StateRecord;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.core.api.stand.StandSlots;
import rotp.core.init.power.ModStands;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.StandPower;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static rotp.addons.twoh.TheWorldOverHeavenAddon.id;
import static rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.part;

@GameTestHolder(TheWorldOverHeavenAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LivingCorpseLimitsGameTests {
    private LivingCorpseLimitsGameTests() {}

    @GameTest(template = "empty", batch = "twohLivingCorpseLimits")
    public static void heartWidensDamageAndHealthFloor(GameTestHelper helper) {
        try (var caster = new OnlinePlayer(helper, 0)) {
            var basic = helper.spawn(EntityType.ZOMBIE, new BlockPos(1, 1, 1));
            var upgraded = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
            for (var target : List.of(basic, upgraded)) {
                Objects.requireNonNull(target.getAttribute(Attributes.MAX_HEALTH)).setBaseValue(100);
                target.setHealth(100);
            }

            write(helper, caster.player, basic, "harm", 40, Set.of());
            write(helper, caster.player, upgraded, "harm", 40, Set.of(part("heart")));
            helper.assertValueEqual(basic.getHealth(), 80F, "harm without a heart");
            helper.assertValueEqual(upgraded.getHealth(), 60F, "harm with a heart");

            write(helper, caster.player, basic, "set_health", 0, Set.of());
            write(helper, caster.player, upgraded, "set_health", 0, Set.of(part("heart")));
            helper.assertValueEqual(basic.getHealth(), 25F, "the quarter-health floor");
            helper.assertTrue(!upgraded.isAlive(), "The heart's zero-health write did not kill");
            helper.succeed();
        }
    }

    @GameTest(template = "empty", batch = "twohLivingCorpseLimits")
    public static void headChangesPlayerTruceDuration(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try (var caster = new OnlinePlayer(helper, 0); var basic = new OnlinePlayer(helper, 1);
             var upgraded = new OnlinePlayer(helper, 2)) {
            server.setPvpAllowed(true);
            write(helper, caster.player, basic.player, "will_pacify", 0, Set.of());
            write(helper, caster.player, upgraded.player, "will_pacify", 0, Set.of(part("head")));
            var timed = OverwriteStates.records(basic.player).getFirst();
            var permanent = OverwriteStates.records(upgraded.player).getFirst();
            helper.assertValueEqual(timed.expiresGameTime() - timed.createdGameTime(), 600L, "base truce duration");
            helper.assertValueEqual(permanent.expiresGameTime(), 0L, "the head's permanent truce");
            helper.assertTrue(attackBlocked(basic.player, caster.player) && attackBlocked(upgraded.player, caster.player),
                    "Neither tier should let the recipient attack the caster while the truce is active");

            // Place these test records at the expiry boundary without advancing other tests' world clock.
            long now = OverwriteStates.gameTime(helper.getLevel());
            basic.player.setData(LivingCorpseLimitsGameTests.<List<StateRecord>>attachment("overwrites"),
                    List.of(new StateRecord(timed.id(), timed.author(), timed.authorName(), timed.operation(),
                            timed.handler(), timed.option(), timed.magnitude(), timed.target(), now - 600,
                            timed.soulsPaid(), timed.hostile(), timed.modifiers(), now, timed.effectValue())));
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(basic.player));
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Pre(upgraded.player));
            helper.assertTrue(!attackBlocked(basic.player, caster.player), "The expired truce still prevented an attack");
            helper.assertTrue(attackBlocked(upgraded.player, caster.player), "The permanent truce expired");
            helper.succeed();
        } finally {
            server.setPvpAllowed(pvp);
        }
    }

    @GameTest(template = "empty", batch = "twohLivingCorpseLimits")
    public static void rightEyeChangesStandRecallLock(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try (var caster = new OnlinePlayer(helper, 0); var basic = new OnlinePlayer(helper, 1);
             var upgraded = new OnlinePlayer(helper, 2)) {
            server.setPvpAllowed(true);
            StandPower baseStand = summon(helper, basic.player);
            StandPower rightEyeStand = summon(helper, upgraded.player);

            write(helper, caster.player, basic.player, "recall_stand", 0, Set.of());
            write(helper, caster.player, upgraded.player, "recall_stand", 0, Set.of(part("right_eye")));
            var key = LivingCorpseLimitsGameTests.<Long>attachment("stand_recall_until");
            long now = OverwriteStates.gameTime(helper.getLevel());
            helper.assertValueEqual(basic.player.getExistingData(key).orElseThrow(), now + 60L, "base summon lock");
            helper.assertValueEqual(upgraded.player.getExistingData(key).orElseThrow(), now + 200L, "right-eye summon lock");

            baseStand.getPowerType().onUserSummonCommand(basic.player, baseStand);
            rightEyeStand.getPowerType().onUserSummonCommand(upgraded.player, rightEyeStand);
            helper.assertTrue(!baseStand.isSummoned() && !rightEyeStand.isSummoned(),
                    "A summon command put a Stand back out while recall was active");
            basic.player.setData(key, now);
            baseStand.getPowerType().onUserSummonCommand(basic.player, baseStand);
            rightEyeStand.getPowerType().onUserSummonCommand(upgraded.player, rightEyeStand);
            helper.assertTrue(baseStand.isSummoned() && !rightEyeStand.isSummoned(),
                    "The elapsed base lock and the active right-eye lock should allow different summon outcomes");
            helper.succeed();
        } finally {
            server.setPvpAllowed(pvp);
        }
    }

    @GameTest(template = "empty", batch = "twohLivingCorpseLimits")
    public static void standProhibitionUsesRightEye(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        boolean pvp = server.isPvpAllowed();
        try (var caster = new OnlinePlayer(helper, 0); var target = new OnlinePlayer(helper, 1)) {
            server.setPvpAllowed(true);
            var power = summon(helper, target.player);
            write(helper, caster.player, target.player, "will_forbid", "stand", 0, Set.of());
            var state = OverwriteStates.records(target.player).getFirst();
            helper.assertTrue(state.expiresGameTime() - state.createdGameTime() == 600
                            && !power.isSummoned() && LivingOverwriteHandlers.forbids(target.player, "stand"),
                    "Using a Stand must be denied for 30 seconds without the right eye");
            write(helper, caster.player, target.player, "will_forbid", "stand", 0, Set.of(part("head")));
            state = OverwriteStates.records(target.player).getFirst();
            helper.assertValueEqual(state.expiresGameTime() - state.createdGameTime(), 600L,
                    "The head does not make the Stand prohibition permanent");
            write(helper, caster.player, target.player, "will_forbid", "stand", 0, Set.of(part("right_eye")));
            helper.assertValueEqual(OverwriteStates.records(target.player).getFirst().expiresGameTime(), 0L,
                    "The right eye makes the Stand prohibition permanent");
            write(helper, caster.player, target.player, "will_forbid", "attack", 0, Set.of(part("right_eye")));
            state = OverwriteStates.records(target.player).getLast();
            helper.assertValueEqual(state.expiresGameTime() - state.createdGameTime(), 1200L,
                    "The right eye leaves the ordinary prohibition at 60 seconds");
            write(helper, caster.player, target.player, "will_forbid", "attack", 0, Set.of(part("head")));
            helper.assertValueEqual(OverwriteStates.records(target.player).getLast().expiresGameTime(), 0L,
                    "The head makes the ordinary prohibition permanent");
            helper.assertValueEqual(OverwriteStates.records(target.player).stream().map(OverwriteStates.StateRecord::option).toList(),
                    List.of("stand", "attack"), "What he is forbidden");
            helper.succeed();
        } finally {
            server.setPvpAllowed(pvp);
        }
    }

    private static void write(GameTestHelper helper, ServerPlayer caster, LivingEntity target, String operation,
                              double magnitude, Set<ResourceLocation> parts) {
        write(helper, caster, target, operation, "", magnitude, parts);
    }

    private static void write(GameTestHelper helper, ServerPlayer caster, LivingEntity target, String operation,
                              String option, double magnitude, Set<ResourceLocation> parts) {
        var op = Objects.requireNonNull(OverwriteDefinitions.current().operation(id(operation)), operation);
        helper.assertTrue(LivingOverwriteHandlers.apply(caster, target, op, option, magnitude, null, 200,
                        TwohCorpseLimits.forParts(op.id(), parts)), "Could not apply " + operation + " with " + parts);
    }

    private static boolean attackBlocked(ServerPlayer attacker, ServerPlayer recipient) {
        return NeoForge.EVENT_BUS.post(new AttackEntityEvent(attacker, recipient)).isCanceled();
    }

    private static StandPower summon(GameTestHelper helper, ServerPlayer user) {
        StandPower power = PowerClass.STAND.attachGet(user);
        power.setStand(ModStands.THE_WORLD.get());
        helper.assertTrue(power.getPowerType().summon(user, power), "Could not summon the fixture Stand");
        return power;
    }

    @SuppressWarnings("unchecked")
    private static <T> AttachmentType<T> attachment(String name) {
        return (AttachmentType<T>) Objects.requireNonNull(NeoForgeRegistries.ATTACHMENT_TYPES.get(id(name)));
    }

    private static final class OnlinePlayer implements AutoCloseable {
        private final ServerPlayer player;
        private final EmbeddedChannel channel;

        private OnlinePlayer(GameTestHelper helper, int offset) {
            var uuid = UUID.randomUUID();
            var profile = new GameProfile(uuid, "OwLimits" + uuid.toString().substring(0, 8));
            var cookie = CommonListenerCookie.createInitial(profile, false);
            var level = helper.getLevel();
            player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
            TwohTestIsolation.of(helper).guard(player);
            player.setGameMode(GameType.SURVIVAL);
            player.setPos(helper.absoluteVec(new Vec3(offset + 0.5, 1, 0.5)));
        }

        @Override
        public void close() {
            try {
                StandSlots.unsummonAll(player);
                player.connection.disconnect(Component.literal("TWOH corpse-limits test complete"));
            } finally {
                channel.finishAndReleaseAll();
            }
        }
    }
}
