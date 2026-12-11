package rotp.addons.kingcrimson.epitaph.sandbox;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import rotp.addons.kingcrimson.epitaph.record.ActorKey;
import rotp.addons.kingcrimson.epitaph.record.RecordedOp;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateLedger;
import rotp.core.api.fate.FateNode;

/**
 * The nodes of a fate that name the one who foresees, brought about on his phantom in the tick they come due as the core
 * brings them about on him: his death by the damage of fate, which no totem, effect or armour answers, an injury down to
 * the recorded health and never below one, an effect put on him. What the phantom suffers is seen and recorded as anything
 * that happens in a room is; what the real node will do is the core's, once, when it comes. A phantom that is already dead
 * or gone is no subject of a node.
 */
final class SandboxFate {
    private SandboxFate() {}

    static void run(SandboxRoom room) {
        for (FatedBeat beat : room.beatsDue()) {
            SandboxRoom.Phantom own = room.info(room.scriptSubject());
            if (own != null && !own.ended() && own.entity instanceof LivingEntity victim && !victim.isRemoved()
                    && !victim.isDeadOrDying()) {
                bring(room, own, victim, beat);
            }
        }
    }

    private static void bring(SandboxRoom room, SandboxRoom.Phantom own, LivingEntity victim, FatedBeat beat) {
        FateNode node = beat.node();
        ResourceLocation kind = node.kind();
        int tick = room.workingTick();
        int before = room.record().ops(tick).size();
        Entity acting = EpitaphSandbox.actor();
        EpitaphSandbox.setActor(victim);
        try {
            if (kind.equals(FateKinds.DEATH)) {
                kill(room, victim);
            } else if (kind.equals(FateKinds.INJURY)) {
                injure(room, victim, node.payload());
            } else if (kind.equals(FateKinds.EFFECT_GAINED)) {
                MobEffectInstance effect = effect(node.payload());
                if (effect != null) {
                    victim.addEffect(effect);
                }
            }
        }
        finally {
            EpitaphSandbox.setActor(acting);
        }
        RecordedOp result = resultOf(room.record().ops(tick), before, ActorKey.of(victim));
        if (result != null) {
            room.fated(beat, result);
            // a death is lived in the tick it comes, as it is when a creature's blow kills
            SandboxDriver.settle(room, own);
        }
    }

    private static DamageSource source(SandboxRoom room) {
        return new DamageSource(room.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(FateLedger.FATE_DAMAGE));
    }

    // As the core does it: the blow first, and if the phantom still stands, its health taken whatever answered the blow.
    private static void kill(SandboxRoom room, LivingEntity victim) {
        DamageSource source = source(room);
        SandboxDamage.hurt(victim, source, Float.MAX_VALUE);
        if (!victim.isRemoved() && !victim.isDeadOrDying()) {
            victim.setHealth(0.0F);
            SandboxDamage.die(room, victim, source);
        }
    }

    // As the core does it: health and absorption lowered to the recorded ones and never raised, no armour in between.
    private static void injure(SandboxRoom room, LivingEntity victim, CompoundTag payload) {
        float target = Math.max(1.0F, recordedHealth(victim, payload));
        float health = victim.getHealth();
        float absorption = victim.getAbsorptionAmount();
        boolean lowered = false;
        if (health > target) {
            victim.setHealth(target);
            lowered = true;
        }
        if (payload.contains("AbsorptionAfter") && absorption > payload.getFloat("AbsorptionAfter")) {
            victim.setAbsorptionAmount(payload.getFloat("AbsorptionAfter"));
            lowered = true;
        }
        if (lowered) {
            DamageSource source = source(room);
            victim.level().broadcastDamageEvent(victim, source);
            float absorbed = Math.max(0.0F, absorption - victim.getAbsorptionAmount());
            ActorKey key = ActorKey.of(victim);
            room.record(new RecordedOp.Damage(key, key, source, health - victim.getHealth() + absorbed, victim.getHealth(), health,
                    absorbed));
        }
    }

    // the recorded health as a share of his maximum then, on his maximum now, as the core does it
    private static float recordedHealth(LivingEntity victim, CompoundTag payload) {
        float recorded = payload.getFloat("HealthAfter");
        float recordedMax = payload.getFloat("MaxHealth");
        float max = victim.getMaxHealth();
        return recordedMax > 0.0F && Math.abs(recordedMax - max) > 1.0E-4F ? recorded / recordedMax * max : recorded;
    }

    @Nullable
    private static MobEffectInstance effect(CompoundTag payload) {
        ResourceLocation id = ResourceLocation.tryParse(payload.getString("Effect"));
        return id == null ? null : BuiltInRegistries.MOB_EFFECT.getHolder(id)
                .map(held -> new MobEffectInstance(held, payload.getInt("Duration"), payload.getInt("Amplifier"),
                        payload.getBoolean("Ambient"), payload.getBoolean("Visible"), payload.getBoolean("ShowIcon")))
                .orElse(null);
    }

    // What came of it to him: his death, else the hit, else the effect put on him; nothing when it did nothing.
    @Nullable
    private static RecordedOp resultOf(List<RecordedOp> ops, int from, ActorKey victim) {
        RecordedOp found = null;
        for (int i = from; i < ops.size(); i++) {
            RecordedOp op = ops.get(i);
            if (op instanceof RecordedOp.Death death && death.victim().equals(victim)) {
                return op;
            }
            if (op instanceof RecordedOp.Damage damage && damage.victim().equals(victim)
                    || op instanceof RecordedOp.Effect effect && effect.victim().equals(victim)) {
                found = op;
            }
        }
        return found;
    }
}
