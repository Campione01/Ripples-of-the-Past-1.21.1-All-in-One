package rotp.addons.oasis.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.client.GroundWaves.Source;
import rotp.addons.oasis.ground.SoftGround;
import rotp.addons.oasis.ground.SunkItem;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** What stirs soft ground now, the bodies and the things in it, with the crumbs they push up. Render thread only. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID, value = Dist.CLIENT)
public final class GroundStir {
    private static final double IN_IT_BLOCKS = 0.1;
    /** Over the last of its way a thing stirs less and less. */
    private static final double CALMS_BLOCKS = 0.12;
    private static final double BREAKS_THROUGH_BLOCKS = 0.3;

    // By identity: to the game two entities with one id are the same.
    private static final Set<ItemEntity> THINGS = new ReferenceOpenHashSet<>();

    private GroundStir() {}

    // They have no list of their own, but each of them is ticked.
    @SubscribeEvent
    public static void onTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof ItemEntity item && item.level().isClientSide() && share(item) > 0) {
            THINGS.add(item);
        }
    }

    static void forget() {
        THINGS.clear();
    }

    /** Whether a thing is on its way down or up somewhere. */
    static boolean hasThings(ClientLevel level) {
        if (THINGS.isEmpty()) {
            return false;
        }
        THINGS.removeIf(item -> item.isRemoved() || item.level() != level || share(item) == 0);
        return !THINGS.isEmpty();
    }

    /** Those that come up. The ground there is hard again. */
    static List<ItemEntity> rising(ClientLevel level, Vec3 camera, double withinBlocks) {
        return !hasThings(level) ? List.of() : THINGS.stream()
                .filter(item -> item.position().closerThan(camera, withinBlocks) && SunkItem.find(item) instanceof SunkItem sunk && !sunk.goesDown())
                .toList();
    }

    /** @param bodies which of the bodies in the ground are to be seen on it */
    static List<Source> in(ClientLevel level, AABB box, Predicate<LivingEntity> bodies) {
        List<Source> sources = new ArrayList<>();
        for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, box,
                body -> !(body instanceof StandEntity) && isInGround(level, body) && bodies.test(body))) {
            sources.add(Source.body(body.getX(), body.getZ()));
            crumble(level, body);
        }
        if (hasThings(level)) {
            for (ItemEntity item : THINGS) {
                if (box.contains(item.position())) {
                    sources.add(thing(level, item));
                }
            }
        }
        return sources;
    }

    static Source thing(ClientLevel level, ItemEntity item) {
        if (SunkItem.find(item) instanceof SunkItem sunk && !sunk.goesDown() && sunk.surfaceY() - item.getY() < BREAKS_THROUGH_BLOCKS
                && level.random.nextInt(2) == 0) {
            BlockPos ground = BlockPos.containing(item.getX(), sunk.surfaceY() - IN_IT_BLOCKS, item.getZ());
            crumb(level, level.getBlockState(ground), item.position(), sunk.surfaceY(), 0.1, 0.3);
        }
        return Source.thing(item.getX(), item.getZ(), share(item));
    }

    private static double share(ItemEntity item) {
        SunkItem sunk = SunkItem.find(item);
        return sunk == null ? 0
                : Mth.clamp((sunk.goesDown() ? item.getY() - sunk.restY() : sunk.surfaceY() - item.getY()) / CALMS_BLOCKS, 0, 1);
    }

    // A few crumbs of the ground round whoever moves in it.
    private static void crumble(ClientLevel level, LivingEntity body) {
        boolean moves = Mth.square(body.getX() - body.xo) + Mth.square(body.getZ() - body.zo) > 1.0E-4;
        BlockState ground = level.getBlockState(BlockPos.containing(body.getX(), body.getY() + IN_IT_BLOCKS, body.getZ()));
        if (!moves || level.random.nextInt(3) != 0) {
            return;
        }
        double top = body.getY();
        while (top < body.getEyeY() && !level.getBlockState(BlockPos.containing(body.getX(), top, body.getZ())).isAir()) {
            top = Math.floor(top) + 1;
        }
        crumb(level, ground, body.position(), top, 0.35, 0.8);
    }

    private static void crumb(ClientLevel level, BlockState ground, Vec3 round, double surfaceY, double from, double to) {
        if (Minecraft.getInstance().isPaused() || ground.isAir()) {
            return;
        }
        RandomSource random = level.random;
        double angle = random.nextDouble() * Math.PI * 2, out = Mth.lerp(random.nextDouble(), from, to);
        level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), round.x + Math.cos(angle) * out, surfaceY + 0.05,
                round.z + Math.sin(angle) * out, 0, 0.08, 0);
    }

    // Others' clients are not told who has sunk. They see it: feet and ground are in one place.
    private static boolean isInGround(ClientLevel level, LivingEntity body) {
        return SoftGround.touches(level, body.getBoundingBox().setMaxY(body.getEyeY()).setMinY(body.getY() + IN_IT_BLOCKS), pos -> false);
    }
}
