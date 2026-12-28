package rotp.addons.tubularbells;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import rotp.core.init.ModParticles;

@GameTestHolder(TubularBellsAddon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FeedbackGameTests {
    private FeedbackGameTests() {}

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void blockedAirwayCues(GameTestHelper h) {
        try (Witness player = new Witness(h)) {
            Airway.recoil(player);
            h.assertTrue(player.sounds.contains(SoundEvents.PLAYER_HURT_DROWN)
                    && player.sounds.contains(SoundEvents.FIREWORK_ROCKET_BLAST)
                    && player.saw(ParticleTypes.CLOUD) && player.saw(ParticleTypes.CRIT)
                    && player.saw(ParticleTypes.DAMAGE_INDICATOR)
                    && "rotp_tubularbells.message.airway_blocked".equals(player.key),
                    "Blocked breath must produce the throat burst, sounds and translated action bar cue");
        }
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void elasticDogBurstsHarmlessly(GameTestHelper h) {
        try (Witness player = new Witness(h)) {
            var bystander = h.spawnWithNoFreeWill(EntityType.VILLAGER, 5, 2, 5);
            BalloonEntity dog = new BalloonEntity(TubularBellsAddon.BALLOON.get(), h.getLevel());
            dog.launch(player, BalloonForm.DOG, bystander.position().add(0, 0.6, 0));
            dog.shape(new ItemStack(Items.IRON_NUGGET), null, false);
            h.assertTrue(h.getLevel().addFreshEntity(dog), "Balloon did not spawn");
            dog.hurt(player.damageSources().generic(), 3);
            h.assertTrue(!dog.reverting() && dog.isPickable(), "A light hit should not destroy the dog");
            dog.hurt(player.damageSources().generic(), 1);
            h.assertTrue(dog.revertTicks() == 5 && !dog.isPickable() && player.saw(ParticleTypes.ITEM)
                    && player.sounds.contains(SoundEvents.IRON_TRAPDOOR_CLOSE)
                    && bystander.getHealth() == bystander.getMaxHealth(), "A puncture should only drop metal");
        }
        h.succeed();
    }

    @GameTest(template = "balloon_room", templateNamespace = TubularBellsAddon.MOD_ID)
    public static void nailEntryAndShardRing(GameTestHelper h) {
        try (Witness player = new Witness(h)) {
            var victim = h.spawnWithNoFreeWill(EntityType.VILLAGER, 5, 2, 5);
            h.assertTrue(Scent.tag(player, victim), "Missing scent");
            BalloonEntity dog = new BalloonEntity(TubularBellsAddon.BALLOON.get(), h.getLevel());
            dog.launch(player, BalloonForm.DOG, victim.position().add(0.25, 0.6, 0));
            // Step contact and four internal ticks separately to observe the exact damage boundary.
            for (int i = 0; i < 4; i++) dog.tick();
            h.assertTrue(!dog.reverting() && victim.getHealth() == 20 && player.saw(ParticleTypes.CRIT),
                    "A lodged nail must wait before reverting");
            dog.tick();
            h.assertTrue(dog.reverting() && victim.getHealth() <= 11 && player.saw(ModParticles.BLOOD.get())
                    && player.saw(ParticleTypes.ITEM), "The nail did not revert at the entry point");
            player.particles.clear();
            BalloonEntity bird = new BalloonEntity(TubularBellsAddon.BALLOON.get(), h.getLevel());
            bird.launch(player, BalloonForm.SWAN, player.position().add(0, 1, 3));
            bird.snap(player);
            Vec3 center = bird.getBoundingBox().getCenter();
            h.assertTrue(player.particles.stream().filter(p -> p.getParticle().getType() == ParticleTypes.CRIT
                    && Math.abs(center.distanceTo(new Vec3(p.getX(), p.getY(), p.getZ())) - 2.5) < 0.001).count() == 16,
                    "Remote fragments should mark the 2.5-block radius");
        }
        h.succeed();
    }

    private static final class Witness extends FakePlayer implements AutoCloseable {
        final List<ClientboundLevelParticlesPacket> particles = new ArrayList<>();
        final List<SoundEvent> sounds = new ArrayList<>();
        final Consumer<PlayLevelSoundEvent.AtPosition> hear = event -> {
            if (event.getSound() != null && event.getPosition().distanceToSqr(position()) < 25) {
                sounds.add(event.getSound().value());
            }
        };
        private final EmbeddedChannel channel;
        String key;

        Witness(GameTestHelper h) {
            super(h.getLevel(), new GameProfile(UUID.randomUUID(), "bell-witness"));
            ServerLevel level = h.getLevel();
            Connection link = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(link);
            connection = new ServerGamePacketListenerImpl(level.getServer(), link, this,
                    CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override
                public void send(Packet<?> packet, PacketSendListener callback) {
                    if (packet instanceof ClientboundLevelParticlesPacket burst) particles.add(burst);
                }
            };
            setGameMode(GameType.SURVIVAL);
            setPos(h.absoluteVec(new Vec3(3.5, 2, 5.5)));
            level.players().add(this);
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, PlayLevelSoundEvent.AtPosition.class, hear);
        }

        @Override
        public void displayClientMessage(Component text, boolean bar) {
            if (bar && text.getContents() instanceof TranslatableContents translation) key = translation.getKey();
        }

        boolean saw(ParticleType<?> type) {
            return particles.stream().anyMatch(packet -> packet.getParticle().getType() == type);
        }

        @Override
        public void close() {
            NeoForge.EVENT_BUS.unregister(hear);
            serverLevel().players().remove(this);
            channel.finishAndReleaseAll();
        }
    }
}
