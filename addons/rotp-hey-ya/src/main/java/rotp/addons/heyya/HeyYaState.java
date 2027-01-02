package rotp.addons.heyya;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandPower;

/** Absolute game ticks let a new observer enter the current clip without replaying its opening. */
@EventBusSubscriber(modid = HeyYaMod.MOD_ID)
public record HeyYaState(boolean active, long summonedAt, long recalledAt, long cheerAt, long luckAt,
                         long pingAt, long detourUntil, long breakUntil, long protectedUntil) {
    static final HeyYaState EMPTY = new HeyYaState(false, 0, 0, 0, 0, 0, 0, 0, 0);
    private static final ResourceLocation STREAK = HeyYaMod.id("pocoloco");

    public static HeyYaState view(LivingEntity user) {
        return user.hasData(HeyYaMod.STATE) ? user.getData(HeyYaMod.STATE) : EMPTY;
    }

    static boolean summoned(LivingEntity user) {
        StandPower power = StandPower.get(user);
        return power != null && power.getPowerType() == HeyYaMod.HEY_YA.get() && power.isSummoned();
    }

    static void luck(LivingEntity user, int value) {
        var attr = user.getAttribute(Attributes.LUCK);
        if (attr == null) return;
        var current = attr.getModifier(STREAK);
        if (value == 0) attr.removeModifier(STREAK);
        else if (current == null || current.amount() != value) {
            attr.addOrUpdateTransientModifier(new AttributeModifier(STREAK, value, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    static void summon(LivingEntity user) {
        luck(user, 3);
        new HeyYaState(true, user.level().getGameTime(), 0, 0, 0, 0, 0, 0, 0).publish(user);
        WindowWrites.resume(user);
    }

    static void recall(LivingEntity user) {
        if (!view(user).active) return;
        Detour.clear(user);
        luck(user, 1);
        var mark = HeyYaWrite.peek(user).getCompound(AdviceState.MARK);
        if (!mark.isEmpty() && !mark.getBoolean("Written") && !mark.hasUUID("Source")) {
            HeyYaWrite.data(user).remove(AdviceState.MARK);
        }
        new HeyYaState(false, view(user).summonedAt, user.level().getGameTime(), 0, 0, 0, 0, 0, 0).publish(user);
        WindowWrites.recall(user);
    }

    /** A rewind to before Hey Ya! takes the Stand without clearing it, and neither this state nor the luck is saved. */
    static void endWithoutStand(LivingEntity user) {
        var luck = user.getAttribute(Attributes.LUCK);
        if (!view(user).active && (luck == null || !luck.hasModifier(STREAK))
                || StandSlots.powers(user).stream().anyMatch(power -> power.getPowerType() == HeyYaMod.HEY_YA.get())) return;
        recall(user);
        luck(user, 0);
    }

    static void tick(LivingEntity user, boolean summoned) {
        HeyYaState state = view(user);
        if (summoned != state.active) {
            if (summoned) summon(user);
            else recall(user);
        }
        luck(user, summoned ? 3 : 1);
        if (!summoned) return;
        long now = user.level().getGameTime();
        if (state.detourUntil > 0) {
            Detour.tick(user);
            if (now >= state.detourUntil) state.startDetour(user, 0);
        }
        if (user instanceof ServerPlayer player && (now - state.summonedAt) % 200 == 199) HeyYaAbility.whisper(player);
    }

    void cheer(LivingEntity user, long now) {
        new HeyYaState(active, summonedAt, recalledAt, now, luckAt, pingAt, detourUntil, breakUntil, protectedUntil).publish(user);
    }

    void ping(LivingEntity user, long now) {
        new HeyYaState(true, summonedAt, 0, cheerAt, luckAt, now, detourUntil, breakUntil, protectedUntil).publish(user);
    }

    void prepare(LivingEntity user, long now) {
        WindowWrites.arm(user, now);
    }

    void windows(LivingEntity user, long charge, long protection, long luck) {
        new HeyYaState(active, summonedAt, recalledAt, cheerAt, luck, pingAt, detourUntil, charge, protection).publish(user);
    }

    void startDetour(LivingEntity user, long until) {
        new HeyYaState(true, summonedAt, 0, cheerAt, luckAt, pingAt, until, breakUntil, protectedUntil).publish(user);
    }

    void trigger(LivingEntity user, long now, int protection) {
        if (protection > 0) WindowWrites.rescue(user, now, protection);
        else windows(user, breakUntil, protectedUntil, now);
    }

    public static boolean encouraged(LivingEntity user) {
        HeyYaState state = view(user);
        long now = user.level().getGameTime();
        Long fromAlly = user.getExistingDataOrNull(HeyYaMod.ALLY_CHEER_UNTIL);
        if (fromAlly != null && now < fromAlly) return true;
        if (!user.level().isClientSide()) return WindowWrites.cheering(user, now);
        return state.cheerAt > 0 && now < state.cheerAt + 160;
    }

    private void publish(LivingEntity user) {
        if (equals(view(user))) return;
        user.setData(HeyYaMod.STATE, this);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(user, new Snapshot(user, this));
    }

    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof LivingEntity target
                && (view(target).active || WindowWrites.hasWindows(target))) {
            PacketDistributor.sendToPlayer(watcher, new Snapshot(target, view(target)));
        }
    }

    @SubscribeEvent
    public static void join(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof LivingEntity user
                && !(user instanceof ServerPlayer) && user.hasData(HeyYaMod.WRITES)) {
            WindowEffects.resume(user);
            WindowWrites.resume(user);
        }
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) refresh(player);
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) refresh(player);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) refresh(player);
    }

    private static void refresh(ServerPlayer player) {
        if (player.hasData(HeyYaMod.WRITES)) WindowEffects.resume(player);
        WindowWrites.resume(player);
        if (summoned(player) && !view(player).active) summon(player);
        else if (player.hasData(HeyYaMod.STATE)) PacketDistributor.sendToPlayer(player, new Snapshot(player, view(player)));
    }

    record Snapshot(int id, UUID uuid, ResourceLocation dimension, HeyYaState state) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(HeyYaMod.id("shoulder"));
        static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC =
                StreamCodec.ofMember(Snapshot::write, Snapshot::read);

        Snapshot(LivingEntity user, HeyYaState state) {
            this(user.getId(), user.getUUID(), user.level().dimension().location(), state);
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeUUID(uuid);
            buf.writeResourceLocation(dimension);
            buf.writeBoolean(state.active);
            buf.writeVarLong(state.summonedAt);
            buf.writeVarLong(state.recalledAt);
            buf.writeVarLong(state.cheerAt);
            buf.writeVarLong(state.luckAt);
            buf.writeVarLong(state.pingAt);
            buf.writeVarLong(state.detourUntil);
            buf.writeVarLong(state.breakUntil);
            buf.writeVarLong(state.protectedUntil);
        }

        private static Snapshot read(RegistryFriendlyByteBuf buf) {
            return new Snapshot(buf.readVarInt(), buf.readUUID(), buf.readResourceLocation(),
                    new HeyYaState(buf.readBoolean(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong(),
                            buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong()));
        }

        static void handle(Snapshot snapshot, IPayloadContext context) {
            var level = context.player().level();
            if (level.dimension().location().equals(snapshot.dimension)
                    && level.getEntity(snapshot.id) instanceof LivingEntity user && user.getUUID().equals(snapshot.uuid)) {
                user.setData(HeyYaMod.STATE, snapshot.state);
            }
        }

        @Override public Type<Snapshot> type() { return TYPE; }
    }
}
