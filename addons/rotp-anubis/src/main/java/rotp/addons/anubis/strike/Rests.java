package rotp.addons.anubis.strike;

import java.util.HashMap;
import java.util.Map;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.BladeInfusions;
import rotp.addons.anubis.api.HolderAct;

/**
 * Until when somebody cannot make their strong strokes again. It lies on them and not in the grip: putting the sword away ends no
 * rest. Known on both sides, not saved.
 *
 * @param endsAtGameTime in ticks of the level's game time
 */
public record Rests(Map<HolderAct, Long> endsAtGameTime) {
    private static final Rests NONE = new Rests(Map.of());
    private static final StreamCodec<ByteBuf, Rests> STREAM_CODEC =
            ByteBufCodecs.<ByteBuf, HolderAct, Long, Map<HolderAct, Long>>map(HashMap::new, HolderAct.STREAM_CODEC, ByteBufCodecs.VAR_LONG)
                    .map(Rests::new, Rests::endsAtGameTime);

    private static final DeferredRegister<AttachmentType<?>> TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, AnubisAddon.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Rests>> TYPE =
            TYPES.register("rests", () -> AttachmentType.builder(() -> NONE).sync(STREAM_CODEC).build());

    public Rests {
        endsAtGameTime = Map.copyOf(endsAtGameTime);
    }

    static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    /** Both sides: how long this one still has to wait for that move; 0 when they need not. */
    public static int ticksLeft(LivingEntity holder, HolderAct act) {
        Rests rests = holder.getExistingDataOrNull(TYPE.get());
        long ends = rests == null ? 0 : rests.endsAtGameTime.getOrDefault(act, 0L);
        return (int) Math.max(ends - holder.level().getGameTime(), 0);
    }

    /** Both sides: how much of the rest after that move is still to come, from 1 when it has just begun to 0 when there is none. */
    public static float shareLeft(LivingEntity holder, HolderAct act) {
        if (act == HolderAct.INFUSE) return (float) ticksLeft(holder, act) / BladeInfusions.RESTS_TICKS;
        Move move = Move.of(act);
        return move == null || move.restTicks() == 0 ? 0 : (float) ticksLeft(holder, act) / move.restTicks();
    }

    public static void afterInfusion(LivingEntity holder) {
        begin(holder, HolderAct.INFUSE, BladeInfusions.RESTS_TICKS);
    }

    static void begin(LivingEntity holder, HolderAct act, int ticks) {
        long now = holder.level().getGameTime();
        Map<HolderAct, Long> ends = new HashMap<>(holder.getData(TYPE.get()).endsAtGameTime);
        ends.values().removeIf(end -> end <= now);
        ends.put(act, now + ticks);
        holder.setData(TYPE.get(), new Rests(ends));
    }
}
