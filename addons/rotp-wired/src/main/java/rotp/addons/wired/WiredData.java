package rotp.addons.wired;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import rotp.core.powersystem.standpower.StandPower;

/** One transient winch per user. Learned skills live on the Stand, never on a cable. */
@EventBusSubscriber(modid = WiredAddon.MOD_ID)
public final class WiredData {
    private static final Set<LivingEntity> SURFACES = Collections.newSetFromMap(new IdentityHashMap<>());
    @ApiStatus.Internal
    public static final Set<LivingEntity> CLIENT_SURFACES = Collections.unmodifiableSet(SURFACES);

    private final WiredHook[] hooks = new WiredHook[2];
    private final int[] directions = new int[2];
    private final WiredPortal session = new WiredPortal();
    final WiredView.Stream view = new WiredView.Stream();
    private boolean active, mouth;
    private Vec3 surface, exit;
    private WiredPackets.State last;
    private LivingEntity clientUser;
    // the client's winch loop (WiredReelSound), untyped as this class is the server's too
    private Object reelSound;
    private ItemStack carriedPlatter = ItemStack.EMPTY;
    private ItemStack feather = ItemStack.EMPTY;

    // Stand equipment occupies neither hand and cannot become a duplicate player drop.
    void equip() {
        if (carriedPlatter.isEmpty()) {
            carriedPlatter = new ItemStack(WiredAddon.PLATTER_ITEM.get());
            feather = new ItemStack(Items.FEATHER);
        }
    }

    void unequip() {
        carriedPlatter = ItemStack.EMPTY;
        feather = ItemStack.EMPTY;
    }

    public Object reelSound() { return reelSound; }
    public void reelSound(Object sound) { reelSound = sound; }

    public ItemStack carriedPlatter() { return carriedPlatter; }
    ItemStack feather() { return feather; }
    public boolean usingCarriedPlatter() {
        return clientUser == null ? session.carried() : (last.mask() & 16) != 0;
    }

    boolean workingLine() {
        for (int slot = 0; slot < 2; slot++) {
            WiredHook hook = hook(slot);
            if (hook != null && hook.workingLine()) return true;
        }
        return false;
    }

    public static WiredData of(LivingEntity user) {
        return user.getData(WiredAddon.PORTAL.get());
    }

    public static boolean activeFor(LivingEntity entity) {
        return entity.hasData(WiredAddon.PORTAL.get()) && of(entity).active();
    }

    static boolean unlocked(LivingEntity user, String id) {
        if ("wired_bait_items".equals(id)) return true;
        StandPower power = StandPower.get(user);
        return power != null && power.getPowerType() == WiredAddon.WIRED.get()
                && power.getCurTypeData().isSkillUnlocked(id);
    }

    public boolean active() { return active; }
    public boolean mouth() { return mouth; }
    public Vec3 surface() { return surface; }
    public Vec3 exit() { return exit; }
    WiredPortal session() { return session; }
    void active(boolean active) { this.active = active; }
    void mouth(boolean mouth) { this.mouth = mouth; }

    void portal(Vec3 surface, Vec3 exit) {
        this.surface = surface;
        this.exit = exit;
    }

    public WiredHook hook(int slot) {
        if (clientUser != null) {
            int id = last.hookId(slot);
            return id >= 0 && clientUser.level().getEntity(id) instanceof WiredHook hook ? hook : null;
        }
        WiredHook hook = hooks[slot];
        return hook != null && hook.isAlive() ? hook : null;
    }

    public boolean deployed(int slot) {
        return clientUser == null ? hook(slot) != null : last.hookId(slot) >= 0;
    }

    public boolean remote(int slot) {
        return clientUser == null ? deployed(slot) && hook(slot).remote() : (last.mask() & (1 << slot)) != 0;
    }

    public boolean reeling(int slot) {
        return clientUser == null ? deployed(slot) && hook(slot).reeling() : (last.mask() & (4 << slot)) != 0;
    }

    void bind(int slot, WiredHook hook) {
        if (hooks[slot] != hook) release(slot);
        hooks[slot] = hook;
    }

    void release(int slot) {
        if (hook(slot) != null) hooks[slot].discard();
        hooks[slot] = null;
        directions[slot] = 0;
    }

    void hold(int slot, int direction) {
        directions[slot] = direction;
        if (clientUser == null && hook(slot) != null) hook(slot).reel(direction);
    }

    boolean held(int slot) { return directions[slot] != 0; }

    void start(LivingEntity user) {
        // The mark can restore a paid sample, but the link itself ends on recall.
        if (!active && user.hasData(WiredAddon.BAIT.get())) session.clear(user);
        if (user instanceof Mob) equip();
        active = true;
        publish(user);
    }

    void tick(LivingEntity user) {
        if (!active) start(user);
        session.tick(user);
        if (user instanceof ServerPlayer player) {
            if (exit != null) WiredView.tick(player, surface, exit);
            else if (last != null && last.exit() != null) WiredView.clear(player);
        }
        for (int slot = 0; slot < 2; slot++) {
            WiredHook hook = hook(slot);
            if (hook == null) {
                if (hooks[slot] != null) release(slot);
            } else if (held(slot)) {
                hook.reel(directions[slot]);
            }
        }
        publish(user);
    }

    void stop(LivingEntity user) {
        if (!active) return;
        active = false;
        session.clear(user);
        release(0);
        release(1);
        if (user instanceof ServerPlayer player) WiredView.clear(player);
        publish(user);
    }

    void apply(LivingEntity user, WiredPackets.State state) {
        clientUser = user;
        last = state;
        active = state.active();
        mouth = state.mouth();
        portal(state.surface(), state.exit());
        if (active && surface != null) SURFACES.add(user);
        else SURFACES.remove(user);
        for (int slot = 0; slot < 2; slot++) {
            if (!deployed(slot)) directions[slot] = 0;
        }
        rotp.addons.wired.client.WiredReelSound.update(user, this);
    }

    private WiredPackets.State snapshot(LivingEntity user) {
        int mask = (remote(0) ? 1 : 0) | (remote(1) ? 2 : 0) | (reeling(0) ? 4 : 0) | (reeling(1) ? 8 : 0);
        if (session.carried()) mask |= 16;
        return new WiredPackets.State(user.level().dimension().location(), user.getUUID(), user.getId(),
                active, mouth, surface, exit, deployed(0) ? hook(0).getId() : -1,
                deployed(1) ? hook(1).getId() : -1, mask);
    }

    void publish(LivingEntity user) {
        WiredPackets.State current = snapshot(user);
        if (!current.equals(last)) {
            last = current;
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(user, current);
        }
    }

    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof LivingEntity user
                && user.hasData(WiredAddon.PORTAL.get()) && of(user).active()) {
            PacketDistributor.sendToPlayer(watcher, of(user).snapshot(user));
        }
    }

    @SubscribeEvent
    static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) returnBait(player);
    }

    @SubscribeEvent
    static void stopping(ServerStoppingEvent event) {
        event.getServer().getPlayerList().getPlayers().forEach(WiredData::returnBait);
    }

    // Pay before the player is saved. Leaving the level happens after that save.
    private static void returnBait(ServerPlayer player) {
        if (player.hasData(WiredAddon.BAIT.get())) of(player).session.clear(player);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof LivingEntity user)) return;
        if (event.getLevel().isClientSide()) SURFACES.remove(user);
        else if (user.hasData(WiredAddon.PORTAL.get())) of(user).stop(user);
    }

    @SubscribeEvent
    static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) SURFACES.removeIf(user -> user.level() == event.getLevel());
    }
}
