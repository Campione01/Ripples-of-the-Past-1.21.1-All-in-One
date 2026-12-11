package rotp.addons.kiss;

import java.util.UUID;

import rotp.core.api.stand.StandNullificationEvent;

import rotp.addons.kiss.entity.KissBombEntity;
import rotp.addons.kiss.entity.KissStickerEntity;
import rotp.addons.kiss.service.KissService;
import rotp.addons.kiss.service.KissTokenService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Kiss's rows of the Disabler table (R773): KS1, another user's stickers in range end as a pulled or bombed sticker
 * ends (every sticker of that attachment goes) and take back the token they granted; KS2, another user's bombs in
 * range are discarded.
 */
@EventBusSubscriber(modid = KissAddon.MOD_ID)
public final class KissNullification {
    private KissNullification() {}

    @SubscribeEvent
    public static void onOthers(StandNullificationEvent.Others event) {
        ServerLevel level = event.getLevel();
        for (KissStickerEntity sticker : level.getEntitiesOfClass(KissStickerEntity.class, event.getRegion(),
                sticker -> sticker.isAlive() && !event.isCaster(sticker.getOwnerUuid()))) {
            if (sticker.isAlive()) {
                endSticker(level, sticker);
            }
        }
        for (KissBombEntity bomb : level.getEntitiesOfClass(KissBombEntity.class, event.getRegion(),
                bomb -> bomb.isAlive() && !event.isCaster(bomb.getOwnerUuid()))) {
            bomb.discard();
        }
    }

    private static void endSticker(ServerLevel level, KissStickerEntity sticker) {
        UUID ownerUuid = sticker.getOwnerUuid();
        ServerPlayer owner = ownerUuid != null ? level.getServer().getPlayerList().getPlayer(ownerUuid) : null;
        switch (sticker.mode()) {
            case LIVING -> {
                KissService.removeMatchingStickers(level, ownerUuid, sticker.getTargetUuid(), null);
                if (owner != null && sticker.getTargetUuid() != null) {
                    KissTokenService.removeEntityTokens(owner, sticker.getTargetUuid());
                }
            }
            case BLOCK -> {
                KissService.removeMatchingStickers(level, ownerUuid, null, sticker.getBlockPos());
                if (owner != null) {
                    KissTokenService.removeBlockTokens(owner, sticker.getBlockPos());
                }
            }
            case FLYING -> {}
        }
        sticker.discard();
    }
}
