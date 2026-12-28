package rotp.addons.anubis.world;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;
import org.slf4j.Logger;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.dwelling.Dwellings;
import rotp.addons.anubis.ground.GroundKeeper;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.addons.anubis.ledger.Arrival;
import rotp.addons.anubis.ledger.SpiritLedger;
import rotp.addons.anubis.sound.AnubisSounds;
import rotp.addons.anubis.sword.SwordSetup;

/**
 * Looks after whoever comes near a ruin. The first one, in a world where nobody has found the spirit, comes upon the sword: it is set
 * down then and not before. Whoever comes near while it stands there hears it, and sees it stir. Server thread only.
 */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class RuinKeeper {
    static final double SWORD_THERE_WITHIN_BLOCKS = 24;
    /** Nobody finds it who passes far below in a cave. */
    private static final double AS_HIGH_OR_DEEP_BLOCKS = 12;
    static final double STIRS_WITHIN_BLOCKS = 6;
    static final int LOOK_EVERY_TICKS = 10;
    private static final int RINGS_AGAIN_AFTER_TICKS = 70;
    private static final int RINGS_AGAIN_SPREAD_TICKS = 90;
    /** The wind carries it so near to the ear: farther away the game would let nobody hear it. */
    private static final double HEARD_FROM_AT_MOST_BLOCKS = 10;
    private static final float RING_VOLUME_NEAR = 1;
    private static final float RING_VOLUME_FAR = 0.5F;
    private static final DustParticleOptions RUBY_LIGHT = new DustParticleOptions(new Vector3f(1, 0.13F, 0.1F), 0.35F);
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    /** Under the loose sand at the hole in the roof. */
    private static final List<Vec3> SAND_TRICKLES_FROM = List.of(new Vec3(5.5, 6.9, 10.5), new Vec3(6.5, 6.9, 9.5), new Vec3(3.5, 6.9, 10.5));
    private static final Logger LOGGER = LogUtils.getLogger();

    /** One player's stay near a ruin with the sword in it; the next one begins when they have been away. */
    private static final class Visit {
        private final RuinSite site;
        private long ringsAtGameTime;
        private boolean stirred;
        private boolean glinted;

        private Visit(RuinSite site, long gameTime) {
            this.site = site;
            ringsAtGameTime = gameTime;
        }
    }

    private static final Map<UUID, Visit> VISITS = new HashMap<>();
    /** Another mod has turned the sword away once: asking it twice a second would send the spirit to and fro. */
    private static boolean turnedAway;

    private RuinKeeper() {}

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && (player.tickCount + player.getId()) % LOOK_EVERY_TICKS == 0) {
            look(player);
        }
    }

    @SubscribeEvent
    static void onLogOut(PlayerEvent.PlayerLoggedOutEvent event) {
        VISITS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        VISITS.clear();
        turnedAway = false;
    }

    private static void look(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        RuinSite site = player.isAlive() && !player.isSpectator() ? near(level, player.position()) : null;
        // What stands in the ruin is loaded a moment later than its blocks.
        if (site == null || !level.areEntitiesLoaded(ChunkPos.asLong(site.toWorld(RuinSite.REST)))) {
            VISITS.remove(player.getUUID());
            return;
        }
        Vec3 way = player.position().subtract(site.toWorld(RuinSite.BLADE_END));
        boolean comesNear = way.horizontalDistance() <= SWORD_THERE_WITHIN_BLOCKS && Math.abs(way.y) <= AS_HIGH_OR_DEEP_BLOCKS;
        LooseBlade sword = leaningIn(level, site);
        if (sword == null && comesNear && !turnedAway && SpiritLedger.get(level.getServer()).mayAppear() && hasRoom(level, site)) {
            sword = setDown(level, site);
        }
        RuinMarks.show(level, site, sheathedAtTheRest(level, site).isEmpty());
        if (sword == null || !comesNear) {
            VISITS.remove(player.getUUID());
            return;
        }
        Visit visit = VISITS.get(player.getUUID());
        if (visit == null || !visit.site.equals(site)) {
            visit = new Visit(site, level.getGameTime());
            VISITS.put(player.getUUID(), visit);
        }
        meet(player, level, visit);
    }

    // -- The ruin ---------------------------------------------------------------------------------------------------------

    /** The nearest ruin that the chunk at this place knows of, or null. No chunk is loaded for it. */
    @Nullable
    static RuinSite near(ServerLevel level, Vec3 from) {
        LevelChunk here = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(from.x), SectionPos.blockToSectionCoord(from.z));
        if (here == null) {
            return null;
        }
        RuinSite nearest = null;
        for (Map.Entry<Structure, LongSet> known : here.getAllReferences().entrySet()) {
            if (!(known.getKey() instanceof RuinStructure)) {
                continue;
            }
            for (long home : known.getValue()) {
                LevelChunk its = level.getChunkSource().getChunkNow(ChunkPos.getX(home), ChunkPos.getZ(home));
                StructureStart start = its == null ? null : its.getStartForStructure(known.getKey());
                RuinSite site = start == null ? null : RuinStructure.siteOf(start);
                if (site != null && (nearest == null || restIsNearer(site, nearest, from))) {
                    nearest = site;
                }
            }
        }
        return nearest;
    }

    private static boolean restIsNearer(RuinSite site, RuinSite than, Vec3 from) {
        return site.toWorld(RuinSite.BLADE_END).distanceToSqr(from) < than.toWorld(RuinSite.BLADE_END).distanceToSqr(from);
    }

    /** The sword at its rest, in its scabbard; null when it is gone or was never there. */
    @Nullable
    static LooseBlade leaningIn(ServerLevel level, RuinSite site) {
        return sheathedAtTheRest(level, site).stream().filter(blade -> SwordStacks.identity(blade.sword()) != null).findFirst().orElse(null);
    }

    /** Also one that the spirit has left. */
    private static List<LooseBlade> sheathedAtTheRest(ServerLevel level, RuinSite site) {
        return level.getEntitiesOfClass(LooseBlade.class, AABB.ofSize(site.toWorld(RuinSite.BLADE_END), 1.5, 1.5, 1.5), blade -> !blade.isBare());
    }

    /** Whether the place is still what it was: the rest is there, and nobody has built or dug where the sword stands. */
    private static boolean hasRoom(ServerLevel level, RuinSite site) {
        BlockPos rest = site.toWorld(RuinSite.REST);
        BlockPos foot = BlockPos.containing(site.toWorld(RuinSite.BLADE_END));
        return isFirm(level, rest) && isFirm(level, foot.below()) && isFree(level, foot) && isFree(level, foot.above());
    }

    private static boolean isFirm(ServerLevel level, BlockPos at) {
        return level.getBlockState(at).isFaceSturdy(level, at, Direction.UP);
    }

    private static boolean isFree(ServerLevel level, BlockPos at) {
        return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty();
    }

    @Nullable
    private static LooseBlade setDown(ServerLevel level, RuinSite site) {
        Vec3 end = site.toWorld(RuinSite.BLADE_END);
        ItemStack sword = Dwellings.bring(level, BlockPos.containing(end), Arrival.Way.RUIN);
        LooseBlade blade = GroundKeeper.setDown(level, end, site.yawInWorld(RuinSite.BLADE_LEANS_TO_DEGREES), sword, false);
        if (!blade.isAddedToLevel()) {
            LOGGER.error("The sword of Anubis could not be set down at {}: something keeps it out of this world. No ruin holds it until the next start",
                    BlockPos.containing(end));
            turnedAway = true;
            Dwellings.goBack(level.getServer());
            return null;
        }
        // The spirit has been here before, and its empty blade was left where it stood: there are never two.
        sheathedAtTheRest(level, site).stream()
                .filter(left -> ItemStack.isSameItemSameComponents(left.sword(), SwordSetup.ANTIQUE_SWORD.toStack()))
                .forEach(Entity::discard);
        return blade;
    }

    // -- Meeting it -------------------------------------------------------------------------------------------------------

    private static void meet(ServerPlayer player, ServerLevel level, Visit visit) {
        Vec3 foot = visit.site.toWorld(RuinSite.BLADE_END);
        if (level.getGameTime() >= visit.ringsAtGameTime) {
            ring(player, visit.site.toWorld(RuinSite.RUBY));
            visit.ringsAtGameTime = level.getGameTime() + RINGS_AGAIN_AFTER_TICKS + level.random.nextInt(RINGS_AGAIN_SPREAD_TICKS);
        }
        if (visit.stirred) {
            if (!visit.glinted) {
                visit.glinted = true;
                glint(level, visit.site);
            }
        } else if (player.position().distanceTo(foot) <= STIRS_WITHIN_BLOCKS && sees(player, level, visit.site)) {
            visit.stirred = true;
            stir(level, visit.site);
        }
    }

    /** From the side where the sword is, softer the farther away it is: for this player's ears alone. */
    private static void ring(ServerPlayer player, Vec3 sword) {
        Vec3 ear = player.getEyePosition();
        Vec3 way = sword.subtract(ear);
        Vec3 from = ear.add(way.scale(Math.min(1, HEARD_FROM_AT_MOST_BLOCKS / way.length())));
        float volume = (float) Mth.clampedLerp(RING_VOLUME_NEAR, RING_VOLUME_FAR, way.length() / SWORD_THERE_WITHIN_BLOCKS);
        player.connection.send(new ClientboundSoundPacket(AnubisSounds.FAR_RINGING, SoundSource.AMBIENT,
                from.x, from.y, from.z, volume, 0.96F + 0.08F * player.getRandom().nextFloat(), player.getRandom().nextLong()));
    }

    private static boolean sees(ServerPlayer player, ServerLevel level, RuinSite site) {
        return level.clip(new ClipContext(player.getEyePosition(), site.toWorld(RuinSite.RUBY.add(0, 0.1, 0)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    /** The sand around its foot trembles once, and more of it trickles through the hole in the roof. */
    private static void stir(ServerLevel level, RuinSite site) {
        Vec3 foot = site.toWorld(RuinSite.BLADE_END);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, SAND), foot.x, foot.y + 0.05, foot.z, 28, 0.28, 0.01, 0.28, 0.05);
        for (Vec3 edge : SAND_TRICKLES_FROM) {
            Vec3 at = site.toWorld(edge);
            level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, SAND), at.x, at.y, at.z, 6, 0.3, 0, 0.3, 0);
        }
        level.playSound(null, foot.x, foot.y, foot.z, AnubisSounds.SAND.get(), SoundSource.BLOCKS, 0.7F, 1);
    }

    /** A moment later the ruby in its guard. */
    private static void glint(ServerLevel level, RuinSite site) {
        Vec3 ruby = site.toWorld(RuinSite.RUBY);
        level.sendParticles(RUBY_LIGHT, ruby.x, ruby.y, ruby.z, 5, 0.025, 0.025, 0.025, 0);
        level.playSound(null, ruby.x, ruby.y, ruby.z, AnubisSounds.GLINT.get(), SoundSource.BLOCKS, 0.5F, 1);
    }
}
