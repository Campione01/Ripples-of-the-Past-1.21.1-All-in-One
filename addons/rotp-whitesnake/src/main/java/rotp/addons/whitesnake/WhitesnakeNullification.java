package rotp.addons.whitesnake;

import java.util.List;

import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;

import rotp.addons.whitesnake.blindness.BlindnessState;
import rotp.addons.whitesnake.blockentity.MeltHeartBlockEntity;
import rotp.addons.whitesnake.buffdisc.BuffDiscState;
import rotp.addons.whitesnake.disguise.WhitesnakeDisguiseEvents;
import rotp.addons.whitesnake.disguise.WhitesnakeDisguiseState;
import rotp.addons.whitesnake.entity.WhitesnakeEntity;
import rotp.addons.whitesnake.entity.projectile.DiscProjectile;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Whitesnake's rows of the Disabler table (R773), on the core's Stand nullification. What another user's Whitesnake keeps
 * up in range ends; the caster's own stays.
 * <ul>
 * <li>A disc in flight drops its disc where it is and ends, as its expiry does. The core leaves it to this answer: a plain
 * discard would delete a Stand disc.</li>
 * <li>WS3: a disc explosion waiting on a creature in range ends without its blast, the caster's too.</li>
 * <li>WS4: Melt Your Heart's melt in range goes, and its effect leaves the creatures in range.</li>
 * <li>WS5, WS6: the user's own Blindness and disguise end.</li>
 * <li>WS1, WS2: a disc taken out is a finished result and stays (decision 2).</li>
 * </ul>
 */
@EventBusSubscriber(modid = WhitesnakeAddon.MOD_ID)
public final class WhitesnakeNullification {
    private WhitesnakeNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (DiscProjectile disc : level.getEntitiesOfClass(DiscProjectile.class, event.getRegion(),
                disc -> disc.isAlive() && !event.isCastersOwn(disc))) {
            disc.endFlight();
        }
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, event.getRegion(),
                LivingEntity::isAlive)) {
            endExplosion(event, living);
            if (living == event.getTarget() || !event.isCaster(living)) {
                living.removeEffect(WhitesnakeAddon.MELT_HEART_EFFECT);
            }
            if (event.isCaster(living)) {
                continue;
            }
            if (living.hasData(WhitesnakeAddon.BLINDNESS_STATE)) {
                BlindnessState blindness = WhitesnakeAddon.blindnessState(living);
                if (blindness.isActive()) {
                    blindness.clear(living, true);
                }
            }
            if (isDisguised(living)) {
                WhitesnakeDisguiseEvents.clearForUser(living);
            }
        }
        // a disguised Stand in range whose user stands outside it
        for (WhitesnakeEntity whitesnake : level.getEntitiesOfClass(WhitesnakeEntity.class, event.getRegion(),
                whitesnake -> whitesnake.isDisguised() && !event.isCastersOwn(whitesnake))) {
            LivingEntity user = whitesnake.getUser();
            if (user != null) {
                WhitesnakeDisguiseEvents.clearForUser(user);
            }
            else {
                whitesnake.clearDisguiseState();
            }
        }
        removeMelts(event, level);
    }

    private static void endExplosion(StandNullificationEvent event, LivingEntity living) {
        if (!living.hasData(WhitesnakeAddon.BUFF_DISC_STATE)) {
            return;
        }
        BuffDiscState state = WhitesnakeAddon.buffDiscState(living);
        if (state.hasPendingExplosion() && !event.isCaster(state.explosionOwner())) {
            state.cancelExplosion();
        }
    }

    private static boolean isDisguised(LivingEntity user) {
        if (WhitesnakeDisguiseState.of(user).isDisguised()) {
            return true;
        }
        StandPower power = StandPower.get(user);
        return power != null
                && power.getSummonedStandEntity() instanceof WhitesnakeEntity whitesnake
                && whitesnake.isDisguised();
    }

    // As MeltHeartBlockEntity.serverTick takes a melt its owner can no longer keep.
    private static void removeMelts(StandNullificationEvent event, ServerLevel level) {
        AABB box = event.getRegion();
        for (int cx = SectionPos.blockToSectionCoord(Mth.floor(box.minX));
                cx <= SectionPos.blockToSectionCoord(Mth.floor(box.maxX)); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(Mth.floor(box.minZ));
                    cz <= SectionPos.blockToSectionCoord(Mth.floor(box.maxZ)); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity blockEntity : List.copyOf(chunk.getBlockEntities().values())) {
                    if (blockEntity instanceof MeltHeartBlockEntity melt
                            && event.isInRange(melt.getBlockPos())
                            && !event.isCaster(melt.ownerId())) {
                        level.removeBlock(melt.getBlockPos(), false);
                    }
                }
            }
        }
    }
}
