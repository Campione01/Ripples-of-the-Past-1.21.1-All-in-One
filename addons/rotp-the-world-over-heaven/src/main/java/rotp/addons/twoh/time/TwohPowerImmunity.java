package rotp.addons.twoh.time;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.TwohConfig;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Mode;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.api.stand.StandNullificationEvent;
import rotp.core.powersystem.standpower.StandPower;

public final class TwohPowerImmunity {
    private static final ResourceLocation SOURCE = TheWorldOverHeavenAddon.id("power_immunity");
    private static final int CONTACT_INTERVAL = 20;
    private static final Map<ServerPlayer, Long> LAST_FX = new WeakHashMap<>();
    private static final Set<ServerPlayer> CONTACT_IN_PROGRESS = Collections.newSetFromMap(new IdentityHashMap<>());
    private static BooleanSupplier contactEnabled = () -> true;
    private static BooleanSupplier immunityEnabled = () -> true;
    private static BiConsumer<LivingEntity, Kind> contactFx = (body, kind) -> {};

    private TwohPowerImmunity() {}

    public static void register() {
        PowerEffectImmunity.register(SOURCE, 100, new PowerEffectImmunity.Provider() {
            @Override
            public Mode mode() {
                return Mode.VOID;
            }

            @Override
            public boolean protects(Entity target) {
                return hasPowerImmunity(target);
            }

            @Override
            public Verdict test(Query query) {
                return query.kind() == Kind.RESTORE || query.kind() == Kind.DISPLACEMENT && query.consented()
                        ? Verdict.PASS : Verdict.VOID;
            }

            @Override
            public Verdict commit(Query query) {
                if (query.target() instanceof LivingEntity body && TwohTimeImmunity.holder(body) instanceof ServerPlayer holder) {
                    postContact(holder);
                    long tick = holder.serverLevel().getGameTime();
                    Long last = LAST_FX.get(holder);
                    if (last == null || tick < last || tick - last >= CONTACT_INTERVAL) {
                        LAST_FX.put(holder, tick);
                        contactFx.accept(body, query.kind());
                    }
                }
                return Verdict.VOID;
            }
        });
        NeoForge.EVENT_BUS.addListener(TwohPowerImmunity::onJoin);
        NeoForge.EVENT_BUS.addListener(TwohPowerImmunity::onLeave);
        NeoForge.EVENT_BUS.addListener(TwohPowerImmunity::onPlayerTick);
    }

    public static void configure(BooleanSupplier contactNegation, BooleanSupplier standEffectImmunity) {
        contactEnabled = Objects.requireNonNull(contactNegation);
        immunityEnabled = Objects.requireNonNull(standEffectImmunity);
    }

    public static BiConsumer<LivingEntity, Kind> setContactFx(BiConsumer<LivingEntity, Kind> sender) {
        var previous = contactFx;
        contactFx = Objects.requireNonNull(sender);
        return previous;
    }

    /** Whether others' powers pass this player or his Stand by. Server side. */
    public static boolean hasPowerImmunity(Entity entity) {
        return TwohConfig.enabled() && immunityEnabled.getAsBoolean()
                && TwohTimeImmunity.holder(entity) instanceof ServerPlayer;
    }

    private static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && hasPowerImmunity(event.getEntity())) {
            PowerEffectImmunity.protect(SOURCE, event.getEntity());
            if (TwohTimeImmunity.holder(event.getEntity()) instanceof ServerPlayer holder) {
                PowerEffectImmunity.protect(SOURCE, holder);
            }
        }
    }

    private static void onLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() && PowerEffectImmunity.isProtected(event.getEntity())) {
            PowerEffectImmunity.unprotect(SOURCE, event.getEntity());
        }
    }

    private static void onPlayerTick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean protectedPlayer = hasPowerImmunity(player);
        if (protectedPlayer) {
            PowerEffectImmunity.protect(SOURCE, player);
        }
        else if (PowerEffectImmunity.isProtected(player)) {
            PowerEffectImmunity.unprotect(SOURCE, player);
        }
        if (protectedPlayer || TheWorldOverHeavenAddon.isTwoh(player)) {
            for (LivingEntity stand : summonedBodies(player)) {
                if (hasPowerImmunity(stand)) {
                    PowerEffectImmunity.protect(SOURCE, stand);
                }
                else if (PowerEffectImmunity.isProtected(stand)) {
                    PowerEffectImmunity.unprotect(SOURCE, stand);
                }
            }
        }
        if (player.tickCount % CONTACT_INTERVAL == 0) {
            postContact(player);
        }
    }

    private static List<LivingEntity> summonedBodies(ServerPlayer holder) {
        StandPower power = StandPower.get(holder);
        var stand = power != null ? power.getSummonedStandEntity() : null;
        return stand != null && TwohTimeImmunity.holder(stand) == holder ? List.of(stand) : List.of();
    }

    private static void postContact(ServerPlayer holder) {
        if (TwohConfig.enabled() && contactEnabled.getAsBoolean() && TwohTimeImmunity.holder(holder) == holder
                && CONTACT_IN_PROGRESS.add(holder)) {
            try {
                StandNullificationEvent.postContact(holder, summonedBodies(holder), SOURCE);
            }
            finally {
                CONTACT_IN_PROGRESS.remove(holder);
            }
        }
    }
}
