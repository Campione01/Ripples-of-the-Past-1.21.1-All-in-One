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
    private static final GoldExperienceDiscoveryLook DISCOVERY = new GoldExperienceDiscoveryLook();

    private GoldExperienceLifeformDiscovery() {
    }

    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.player.isCreative() || mc.player.isSpectator()
                || !(mc.hitResult instanceof EntityHitResult hitResult)) {
            lastLookedAt = null;
            DISCOVERY.reset();
            return;
        }
        if (mc.isPaused()) {
            return;
        }
        Entity entity = hitResult.getEntity();
        if (entity == mc.player || !entity.isAlive() || entity.distanceToSqr(mc.player) > MAX_DISTANCE_SQR) {
            lastLookedAt = null;
            DISCOVERY.reset();
            return;
        }

        GoldExperienceLifeformState state = GoldExperienceLifeformState.get(mc.player);
        if (entity != lastLookedAt) {
            lastLookedAt = entity;
            if (DISCOVERY.start(EntitySubtype.getMatchingSubtypes(entity)
                    .map(subtype -> subtype.getId().toString()), state)) {
                PacketDistributor.sendToServer(new ClGEMetLifeformPacket(entity.getId()));
            }
            return;
        }
        if (!DISCOVERY.confirm(state)) {
            return;
        }
        MetEntityTypeToast.addOrUpdate(mc.getToasts(), entity.getType());
        mc.getSoundManager().play(new SimpleSoundInstance(SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.MASTER,
                0.5F, 2.0F, RandomSource.create(), entity.getX(), entity.getY(0.5), entity.getZ()));
    }
}
