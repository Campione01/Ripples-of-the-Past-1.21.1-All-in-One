package rotp.core.impl.stands.goldexperience.client;

import rotp.core.network.c2s.ClGEMetLifeformPacket;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.impl.stands.goldexperience.GoldExperienceLifeformState;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.network.PacketDistributor;

public final class GoldExperienceLifeformDiscovery {
    private static final double MAX_DISTANCE_SQR = 144.0D;
    private static Entity lastLookedAt;
    private static boolean awaitingDiscovery;

    private GoldExperienceLifeformDiscovery() {
    }

    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || !(mc.hitResult instanceof EntityHitResult hitResult)) {
            lastLookedAt = null;
            awaitingDiscovery = false;
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        Entity entity = hitResult.getEntity();
        if (entity == mc.player || !entity.isAlive() || entity.distanceToSqr(mc.player) > MAX_DISTANCE_SQR) {
            lastLookedAt = null;
            awaitingDiscovery = false;
            return;
        }

        GoldExperienceLifeformState state = GoldExperienceLifeformState.get(mc.player);
        if (entity != lastLookedAt) {
            lastLookedAt = entity;
            awaitingDiscovery = EntitySubtype.getMatchingSubtypes(entity)
                    .anyMatch(subtype -> !state.hasMetLifeform(subtype.getId().toString()));
            if (awaitingDiscovery) {
                PacketDistributor.sendToServer(new ClGEMetLifeformPacket(entity.getId()));
            }
            return;
        }
        if (!awaitingDiscovery || EntitySubtype.getMatchingSubtypes(entity)
                .noneMatch(subtype -> state.isNewUnseen(subtype.getId().toString()))) {
            return;
        }
        awaitingDiscovery = false;
        MetEntityTypeToast.addOrUpdate(mc.getToasts(), entity.getType());
        mc.getSoundManager().play(new SimpleSoundInstance(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER,
                0.5F, 2.0F, RandomSource.create(), entity.getX(), entity.getY(0.5), entity.getZ()));
    }
}
