package rotp.addons.bastet;

import java.util.List;

import rotp.addons.bastet.block.BastetOutletBlockEntity;
import rotp.addons.bastet.magnet.MagnetizedData;
import rotp.core.api.stand.StandNullificationEvent;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Bastet's rows of the Disabler table (R773).
 * <ul>
 * <li>BA1: another user's outlet in range goes as an outlet whose owner left does, and frees the creatures around it.</li>
 * <li>BA2: every magnetized creature in range is freed: the magnetization keeps no owner.</li>
 * <li>BA3: the Curse of Binding the magnetism put on armor comes off every creature in range, mobs included, which
 * the armor lock never did for a mob. The items the magnetism held drop on their own once the holder is freed.</li>
 * </ul>
 */
@EventBusSubscriber(modid = BastetAddon.MOD_ID)
public final class BastetNullification {
    private BastetNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        AABB box = event.getRegion();
        for (int chunkX = SectionPos.blockToSectionCoord(box.minX);
                chunkX <= SectionPos.blockToSectionCoord(box.maxX); chunkX++) {
            for (int chunkZ = SectionPos.blockToSectionCoord(box.minZ);
                    chunkZ <= SectionPos.blockToSectionCoord(box.maxZ); chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity blockEntity : List.copyOf(chunk.getBlockEntities().values())) {
                    if (blockEntity instanceof BastetOutletBlockEntity outlet && event.isInRange(outlet.getBlockPos())
                            && !event.isCaster(outlet.getOwnerUUID())) {
                        outlet.dismantle(level);
                    }
                }
            }
        }
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, box)) {
            MagnetizedData.clearMagnetization(living);
            BastetEvents.unlockArmor(living);
        }
    }
}
