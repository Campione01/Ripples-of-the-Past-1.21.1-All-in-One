package rotp.addons.d4c;

import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The spine's rescue clears its holder's effects one by one (R773 pass 3, a server crash): a listener of a removal may
 * change his other effects, as King Crimson's erase does when it ends, and removeAllEffects' iterator did not survive it.
 */
@GameTestHolder(D4CAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class D4CSpineRescueGameTests {
    private D4CSpineRescueGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 20, batch = "d4c_spine_rescue_effect_walk")
    public static void theSpineRescueSurvivesAListenerThatChangesEffects(GameTestHelper helper) {
        ServerPlayer player = silentPlayer(helper, "d4c-spine-rescue");
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 400));
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 400));
        player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400));
        UUID id = player.getUUID();
        boolean[] active = {true};
        Consumer<MobEffectEvent.Remove> endsLikeAnErase = event -> {
            if (active[0] && event.getEntity().getUUID().equals(id) && event.getEffect().is(MobEffects.MOVEMENT_SPEED)) {
                event.getEntity().removeEffect(MobEffects.NIGHT_VISION);
                event.getEntity().addEffect(new MobEffectInstance(MobEffects.LUCK, 400));
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, MobEffectEvent.Remove.class, endsLikeAnErase);
        try {
            player.hurt(player.damageSources().genericKill(), 1000.0F);
        }
        finally {
            active[0] = false;
            NeoForge.EVENT_BUS.unregister(endsLikeAnErase);
        }
        helper.assertTrue(player.isAlive() && player.getHealth() >= 1.0F && player.hasEffect(MobEffects.REGENERATION),
                "the spine did not rescue its holder: alive " + player.isAlive() + ", health " + player.getHealth());
        helper.assertTrue(!player.hasEffect(MobEffects.MOVEMENT_SPEED) && !player.hasEffect(MobEffects.DIG_SPEED)
                        && !player.hasEffect(MobEffects.NIGHT_VISION),
                "the rescue left an effect it was to clear: " + player.getActiveEffects());
        player.discard();
        helper.succeed();
    }

    // EP3-18: a death fate has settled, carried by the attacker's blow, is not undone by the spine: the blow is a killing
    // one, so the spine is asked.
    // NH-01 (the owner's rule, 2026-11-22: Epitaph never leaves its caster worse off than without it): a blow Epitaph
    // capped that still kills him at his health now (he took 15 in the vision at 20; he stands at 12) is answered by the
    // spine as without Epitaph. The spine hears the blow's natural amount before the cap lessens it.
    @GameTest(template = "empty", timeoutTicks = 40, batch = "d4c_spine_rescue_capped")
    public static void theSpineRescuesFromACappedBlowThatStillKills(GameTestHelper helper) {
        ServerPlayer player = silentPlayer(helper, "d4c-spine-capped");
        player.setGameMode(GameType.SURVIVAL);
        unprotect(player);
        player.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        player.setHealth(12.0F);
        net.minecraft.world.entity.monster.Zombie zombie = zombie(helper);
        MinecraftServer server = helper.getLevel().getServer();
        var fate = rotp.core.api.fate.FateLedger.apply(server, rotp.core.api.fate.FateLedger.settled(server,
                D4CAddon.id("gametest_capped_hit"), java.util.List.of(rotp.core.api.fate.SettledNode.injury(player.getUUID(), 2,
                        5.0F, 20.0F, null, false).carriedBy(zombie.getUUID(), 30, 15.0F))), rotp.core.api.fate.ApplyRequest.plain())
                .orElseThrow();
        helper.runAfterDelay(6, () -> player.hurt(player.damageSources().mobAttack(zombie), 30.0F));
        helper.runAfterDelay(8, () -> {
            boolean alive = player.isAlive();
            boolean rescued = player.hasEffect(MobEffects.REGENERATION);
            int applied = fate.summary().applied();
            fate.end(D4CAddon.id("gametest_over"));
            zombie.discard();
            player.discard();
            helper.assertTrue(alive && rescued, "the spine did not answer the capped killing blow: alive " + alive + ", rescued " + rescued);
            helper.assertTrue(applied == 1, "the blow took its cap: " + applied);
            helper.succeed();
        });
    }

    // A dodge is decided before the spine hears of the hit: an evaded killing blow is no blow, and the spine is kept.
    @GameTest(template = "empty", timeoutTicks = 40, batch = "d4c_spine_rescue_dodged")
    public static void anEvadedKillingBlowSpendsNoRescue(GameTestHelper helper) {
        ServerPlayer player = silentPlayer(helper, "d4c-spine-dodged");
        player.setGameMode(GameType.SURVIVAL);
        unprotect(player);
        player.getInventory().add(new ItemStack(D4CAddon.COMPLETE_SAINT_CORPSE.get()));
        net.minecraft.world.entity.monster.Zombie zombie = zombie(helper);
        MinecraftServer server = helper.getLevel().getServer();
        var fate = rotp.core.api.fate.FateLedger.apply(server, rotp.core.api.fate.FateLedger.settled(server,
                D4CAddon.id("gametest_dodged"), java.util.List.of(rotp.core.api.fate.SettledNode.evaded(player.getUUID(), 2,
                        zombie.getUUID(), 20, 0, null))), rotp.core.api.fate.ApplyRequest.plain()).orElseThrow();
        helper.runAfterDelay(6, () -> player.hurt(player.damageSources().mobAttack(zombie), 1000.0F));
        helper.runAfterDelay(8, () -> {
            float health = player.getHealth();
            boolean rescued = player.hasEffect(MobEffects.REGENERATION);
            fate.end(D4CAddon.id("gametest_over"));
            zombie.discard();
            player.discard();
            helper.assertTrue(health == 20.0F && !rescued, "the evaded blow spent the spine: health " + health + ", rescued " + rescued);
            helper.succeed();
        });
    }

    private static net.minecraft.world.entity.monster.Zombie zombie(GameTestHelper helper) {
        net.minecraft.world.entity.monster.Zombie zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(helper.getLevel());
        helper.assertTrue(zombie != null, "Setup: no zombie");
        Vec3 near = helper.absoluteVec(new Vec3(3.5D, 2.0D, 1.5D));
        zombie.moveTo(near.x, near.y, near.z, 90.0F, 0.0F);
        zombie.setNoAi(true);
        helper.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    private static void unprotect(ServerPlayer player) {
        try {
            // a real player loses this join protection in his connection's tick, which this player does not run
            java.lang.reflect.Field protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            protection.setAccessible(true);
            protection.setInt(player, 0);
        }
        catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not reach ServerPlayer.spawnInvulnerableTime", error);
        }
    }

    private static ServerPlayer silentPlayer(GameTestHelper helper, String name) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        ServerPlayer player = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        new SilentListener(server, connection, player, CommonListenerCookie.createInitial(profile, false));
        Vec3 at = helper.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        level.addNewPlayer(player);
        return player;
    }

    private static final class SilentListener extends ServerGamePacketListenerImpl {
        private SilentListener(MinecraftServer server, Connection connection, ServerPlayer player, CommonListenerCookie cookie) {
            super(server, connection, player, cookie);
        }

        @Override
        public void send(Packet<?> packet) {}

        @Override
        public void send(Packet<?> packet, PacketSendListener sendListener) {}
    }
}
