package rotp.addons.ultimate_lifeform.client;

import java.util.Locale;

import javax.annotation.Nullable;

import rotp.addons.ultimate_lifeform.action.UltimateLifeformAcceptance.ClientReceipt;
import rotp.addons.ultimate_lifeform.entity.SendoRingOptions;
import rotp.addons.ultimate_lifeform.entity.UltimateAreaEffectEntity;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.CritParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.Direction;

/** 1.16 UltimateSendoHamonParticle: a spark that runs with the edge of its wave along the faces of the blocks. */
public final class UltimateSendoParticle extends CritParticle {
    @Nullable private final Direction.Axis axis;

    UltimateSendoParticle(ClientLevel level, double x, double y, double z, double xd, double yd, double zd,
            SpriteSet sprites, @Nullable Direction.Axis axis) {
        super(level, x, y, z, xd, yd, zd);
        this.axis = axis;
        setParticleSpeed(xd, yd, zd);
        setLifetime(UltimateAreaEffectEntity.WAVE_TICKS);
        pickSprite(sprites);
        setColor(1.0F, 1.0F, 1.0F);
    }

    // neither the drag and the fall nor the darkening of a crit
    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
        }
        else {
            move(xd, yd, zd);
        }
    }

    @Override
    public int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public void render(VertexConsumer vertices, Camera camera, float partialTick) {
        if (axis != null && !SendoRingOptions.isOnBlockFace(level, axis, x, y, z)) {
            return;
        }
        super.render(vertices, camera, partialTick);
        UltimateLifeformClientAcceptance.recordGlobalVisual(
                ClientReceipt.RAINBOW_SENDO_PARTICLE,
                ClientReceipt.RAINBOW_SENDO_PARTICLE.name().toLowerCase(Locale.ROOT),
                x, y, z);
    }
}
