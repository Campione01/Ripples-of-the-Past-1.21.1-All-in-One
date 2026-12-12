package rotp.addons.tusk.state;

import java.lang.reflect.Method;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PlayerRideable;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import rotp.addons.tusk.TuskAddon;
import rotp.addons.tusk.TuskConfig;
import rotp.core.api.simulation.EntitySimulations;
import rotp.core.powersystem.standpower.StandPower;

import static rotp.addons.tusk.TuskAddon.ACT_2;
import static rotp.addons.tusk.TuskAddon.ACT_3;
import static rotp.addons.tusk.TuskAddon.ACT_4;

public final class TuskEvolution {
    private static final String UNLOCKS = "UnlockedActs";
    private static final String LEGACY_PENDING = "LegacyEvolutionPending";
    private static final String GATES = "EvolutionGates";
    private static final int LESSON_GATE = 1 << ACT_2;
    private static final int CORPSE_GATE = 1 << ACT_3;
    private static final int MOUNT_GATE = 1 << ACT_4;
    private static final int ALL_GATES = LESSON_GATE | CORPSE_GATE | MOUNT_GATE;
    private static final int MOUNT_RANGE = 10;
    private static final ResourceLocation STEEL_BALL = ResourceLocation.fromNamespaceAndPath("rotp_spin", "steel_ball");
    private static final ResourceLocation LEGS = corpseId("legs");
    private static final ResourceLocation SPINE = corpseId("spine");
    private static final ResourceLocation COMPLETE = ResourceLocation.fromNamespaceAndPath("rotp_d4c",
            "complete_saint_corpse");

    private final Player owner;
    private int unlockedActs;
    private int clientGates = ALL_GATES;
    private int lastServerGates = -1;
    private boolean legacyPending;
    private boolean readSave;

    TuskEvolution(Player owner) {
        this.owner = owner;
    }

    public boolean meetsResolve(int act) {
        StandPower power = StandPower.get(owner);
        return power != null && act <= power.getResolveLevel();
    }

    public boolean isGateLocked(int act) {
        int gates = owner.level().isClientSide() ? clientGates : serverGates();
        // Older saves can have ACT4 recorded without ACT3. Keep the unlock, but require ACT3 to use it.
        return (gates & (1 << act)) != 0 && (!hasUnlock(act) || act == ACT_4 && !hasUnlock(ACT_3));
    }

    public boolean canChooseAct(int act) {
        return meetsResolve(act) && !isGateLocked(act);
    }

    public boolean hasUnlock(int act) {
        return (unlockedActs & (1 << act)) != 0;
    }

    public void markLegacyOnLogin() {
        if (!readSave) {
            legacyPending = true;
        }
    }

    void markLegacyMigration() {
        legacyPending = true;
    }

    public void refresh() {
        if (!(owner instanceof ServerPlayer player) || !TuskAddon.isTuskUser(owner)) {
            return;
        }

        int previous = unlockedActs;
        readRecordedUnlocks(player);
        int gates = serverGates();
        int eligible = 0;
        for (int act = ACT_2; act <= ACT_4; act++) {
            if (meetsResolve(act)) {
                eligible |= 1 << act;
            }
        }
        boolean grandfather = legacyPending && isManga();
        if (grandfather) {
            unlockedActs |= eligible;
            legacyPending = false;
        }
        int earned = eligible & ~unlockedActs & ~gates;
        if ((eligible & ~unlockedActs & gates & LESSON_GATE) != 0 && SpinLesson.of(owner) >= 4) {
            earned |= LESSON_GATE;
        }
        unlockedActs |= earned;
        rememberUnlocks(player);
        if (isManga()) {
            for (int act = ACT_2; act <= ACT_4; act++) {
                if ((earned & (1 << act)) != 0) {
                    announce(player, act);
                }
            }
        }
        if (unlockedActs != previous || gates != lastServerGates) {
            lastServerGates = gates;
            TuskStateSync.send(player);
        }
    }

    // Snapshot one step before the core raises Resolve. A single entry cannot grant both ACT3 and ACT4.
    public int onResolveEntering() {
        refresh();
        int gates = serverGates();
        if ((gates & CORPSE_GATE) != 0 && !hasUnlock(ACT_3) && hasUnlock(ACT_2)
                && carries(LEGS) && carries(SPINE)) {
            return ACT_3;
        }
        if ((gates & MOUNT_GATE) != 0 && !hasUnlock(ACT_4) && hasUnlock(ACT_3)
                && meetsSpinRequirements() && hasMount()) {
            return ACT_4;
        }
        return -1;
    }

    private boolean meetsSpinRequirements() {
        return !ModList.get().isLoaded("rotp_spin") || SpinLesson.of(owner) >= 5
                && owner.isHolding(stack -> STEEL_BALL.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())));
    }

    private boolean hasMount() {
        if (owner.getVehicle() instanceof LivingEntity mount && mount.isAlive()) {
            return true;
        }
        return !owner.level().getEntitiesOfClass(LivingEntity.class, owner.getBoundingBox().inflate(MOUNT_RANGE),
                this::isNearbyMount).isEmpty();
    }

    private boolean isNearbyMount(LivingEntity entity) {
        if (!entity.isAlive() || owner.distanceToSqr(entity) > MOUNT_RANGE * MOUNT_RANGE) {
            return false;
        }
        if (entity instanceof AbstractHorse horse) {
            return horse.isTamed();
        }
        return entity instanceof PlayerRideable && entity instanceof OwnableEntity owned
                && owner.getUUID().equals(owned.getOwnerUUID());
    }

    public void onResolveEntered(int act) {
        if (owner instanceof ServerPlayer player && (act == ACT_3 || act == ACT_4)
                && meetsResolve(act) && !hasUnlock(act)) {
            unlockedActs |= 1 << act;
            rememberUnlocks(player);
            announce(player, act);
            TuskStateSync.send(player);
        }
    }

    public void readRecordedUnlocks(ServerPlayer player) {
        unlockedActs |= TuskEvolutionLedger.get(player.server).unlocks(player.getUUID()) & ALL_GATES;
    }

    private void rememberUnlocks(ServerPlayer player) {
        // An Epitaph copy of a player stands under a pooled UUID: the ledger is the real player's.
        if (EntitySimulations.isSimulated(player)) {
            return;
        }
        TuskEvolutionLedger.get(player.server).remember(player.getUUID(), unlockedActs);
    }

    // D4C's own rule: carried, worn in its Curios slots or absorbed, the complete corpse counting as each part (a
    // replica is another item); without that API, the inventory and the complete corpse
    private boolean carries(ResourceLocation part) {
        Boolean held = SaintCorpse.has(owner, part);
        if (held != null) {
            return held;
        }
        return owner.getInventory().contains(stack -> {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            return part.equals(id) || COMPLETE.equals(id);
        });
    }

    private static void announce(ServerPlayer player, int act) {
        player.displayClientMessage(Component.translatable("gui.rotp_t.act_wheel.unlocked", act + 1), true);
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, player.getSoundSource(), 0.7F, 1.1F);
    }

    private static boolean isManga() {
        return TuskConfig.EVOLUTION_ROUTE.get() == TuskConfig.EvolutionRoute.MANGA;
    }

    private static int serverGates() {
        if (!isManga()) {
            return 0;
        }
        return MOUNT_GATE | (ModList.get().isLoaded("rotp_spin") ? LESSON_GATE : 0)
                | (ModList.get().isLoaded("rotp_d4c") ? CORPSE_GATE : 0);
    }

    private static ResourceLocation corpseId(String part) {
        return ResourceLocation.fromNamespaceAndPath("rotp_d4c", "saint_corpse_" + part);
    }

    void save(CompoundTag tag) {
        tag.putInt(UNLOCKS, unlockedActs);
        if (legacyPending) {
            tag.putBoolean(LEGACY_PENDING, true);
        }
    }

    void load(CompoundTag tag) {
        unlockedActs |= tag.getInt(UNLOCKS) & ALL_GATES;
        legacyPending = !tag.contains(UNLOCKS, Tag.TAG_ANY_NUMERIC) || tag.getBoolean(LEGACY_PENDING);
        readSave = true;
    }

    void writeSync(CompoundTag tag) {
        tag.putInt(GATES, serverGates());
    }

    void readSync(CompoundTag tag) {
        unlockedActs = tag.getInt(UNLOCKS) & ALL_GATES;
        clientGates = tag.getInt(GATES) & ALL_GATES;
    }

    private static final class SaintCorpse {
        private static final Method HAS_PART = findHasPart();
        private static boolean readFailed;

        private static Method findHasPart() {
            if (!ModList.get().isLoaded("rotp_d4c")) {
                return null;
            }
            try {
                return Class.forName("rotp.addons.d4c.D4CSaintCorpse")
                        .getMethod("hasPart", LivingEntity.class, ResourceLocation.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                LogUtils.getLogger().warn("Tusk could not find D4C's Saint Corpse API", e);
                return null;
            }
        }

        /** D4C's answer, or null without D4C's API. */
        private static Boolean has(LivingEntity owner, ResourceLocation part) {
            if (HAS_PART == null || readFailed) {
                return null;
            }
            try {
                return (Boolean) HAS_PART.invoke(null, owner, part);
            } catch (ReflectiveOperationException | LinkageError e) {
                readFailed = true;
                LogUtils.getLogger().warn("Tusk could not read the Saint Corpse parts", e);
                return null;
            }
        }
    }

    private static final class SpinLesson {
        private static final Method READ = findReader();
        private static boolean readFailed;

        private static Method findReader() {
            try {
                return Class.forName("rotp.addons.spin.power.SpinData").getMethod("lessonOf", LivingEntity.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                LogUtils.getLogger().warn("Tusk could not find Spin's lesson API", e);
                return null;
            }
        }

        private static int of(LivingEntity player) {
            if (READ == null || readFailed) {
                return 0;
            }
            try {
                return (int) READ.invoke(null, player);
            } catch (ReflectiveOperationException | LinkageError e) {
                readFailed = true;
                LogUtils.getLogger().warn("Tusk could not read the Spin lesson", e);
                return 0;
            }
        }
    }
}
