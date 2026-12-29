package rotp.addons.d4c;

import java.util.List;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.addons.d4c.network.D4CPayloads;
import rotp.addons.d4c.network.SaintCorpseXrayGlowPayload;

final class D4CCorpseMalice {
    private static final double RANGE = 16.0D;
    private static final int COOLDOWN = 6 * 20;
    private static final String READY_AT = "rotp_d4c.corpse_malice_ready_at";

    private D4CCorpseMalice() {}

    static void tick(ServerPlayer holder) {
        if (holder.tickCount % 5 != 0) return;
        var level = holder.serverLevel();
        long now = level.getGameTime();
        var persisted = holder.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (persisted.getLong(READY_AT) > now || !D4CPayloads.canReceive(holder, SaintCorpseXrayGlowPayload.TYPE)) {
            return;
        }

        LivingEntity nearest = null;
        double closest = RANGE * RANGE;
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, holder.getBoundingBox().inflate(RANGE))) {
            double distance = holder.distanceToSqr(other);
            if (distance <= closest && threatens(holder, other, now)) {
                nearest = other;
                closest = distance;
            }
        }
        if (nearest == null) return;

        persisted.putLong(READY_AT, now + COOLDOWN);
        holder.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        holder.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(
                SoundEvents.WARDEN_HEARTBEAT), SoundSource.PLAYERS, nearest.getX(), nearest.getY(), nearest.getZ(),
                0.3F, 1.0F, holder.getRandom().nextLong()));
        PacketDistributor.sendToPlayer(holder, new SaintCorpseXrayGlowPayload(List.of(nearest.getId()), true));
    }

    private static boolean threatens(ServerPlayer holder, LivingEntity other, long now) {
        if (other == holder || !other.isAlive()) return false;
        boolean suspect = other instanceof ServerPlayer || other instanceof Mob mob && mob.getTarget() == holder;
        // The Corpse Light counts players as allies until either side fights, including through a Stand.
        if (!suspect || D4CCorpseLight.isAlly(holder, other, now)) return false;
        if (other.isInvisibleTo(holder) || other.hasEffect(MobEffects.INVISIBILITY)) return true;
        Vec3 offset = other.position().subtract(holder.position());
        return holder.getLookAngle().dot(offset) < 0.0D && other.getKnownMovement().dot(offset) < 0.0D;
    }
}
