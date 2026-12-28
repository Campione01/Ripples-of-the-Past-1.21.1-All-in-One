package rotp.addons.d4c.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.d4c.D4CAddon;
import rotp.addons.d4c.D4CConfig;
import rotp.addons.d4c.D4CSaintCorpse;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import rotp.core.subsystems.entity_playerwrapper.EntityAsPlayerWrapper;

/**
 * What stays where a player with absorbed Saint Corpse parts died (R773 corpse design, section 2): an invisible spot
 * that gives off golden light for a minute (config {@code remainsTicks}). Another player who holds use on it for
 * {@code remainsDrawTicks} draws one of the dead player's parts out as a stack; what nobody takes stays with him. It is
 * not saved, so a server stop simply ends it.
 */
public final class D4CCorpseRemainsEntity extends Entity {
    // a held use repeats the interaction every 4 ticks; a longer gap starts the draw over
    private static final int HOLD_GAP_TICKS = 8;

    @Nullable
    private UUID owner;
    private final List<ResourceLocation> parts = new ArrayList<>();
    private final Map<UUID, long[]> drawing = new HashMap<>();
    private int age;

    public D4CCorpseRemainsEntity(EntityType<? extends D4CCorpseRemainsEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public static void spawn(ServerPlayer dead, Set<ResourceLocation> absorbed) {
        D4CCorpseRemainsEntity remains = D4CAddon.CORPSE_REMAINS.get().create(dead.serverLevel());
        if (remains == null) {
            return;
        }
        remains.moveTo(dead.getX(), dead.getY(), dead.getZ(), 0.0F, 0.0F);
        remains.owner = dead.getUUID();
        remains.parts.addAll(absorbed);
        dead.serverLevel().addFreshEntity(remains);
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public List<ResourceLocation> parts() {
        return List.copyOf(parts);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();
        Level level = level();
        if (level.isClientSide()) {
            if (tickCount % 4 == 0) {
                level.addParticle(D4CAddon.GOLD_LIGHT.get(),
                        getX() + (random.nextDouble() - 0.5D) * 0.8D, getY() + random.nextDouble() * 0.6D,
                        getZ() + (random.nextDouble() - 0.5D) * 0.8D, 0.0D, 0.02D, 0.0D);
            }
            return;
        }
        age++;
        if (age >= D4CConfig.remainsTicks() || parts.isEmpty() || owner == null) {
            discard();
        }
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer drawer)) {
            return InteractionResult.SUCCESS;
        }
        // the registry looks for a part's holder by their id: borrowed hands it never finds, and the part becomes a replica
        if (owner == null || owner.equals(drawer.getUUID()) || drawer.isSpectator()
                || drawer instanceof EntityAsPlayerWrapper) {
            return InteractionResult.PASS;
        }
        long now = level().getGameTime();
        long[] progress = drawing.get(drawer.getUUID());
        if (progress == null || now - progress[1] > HOLD_GAP_TICKS) {
            progress = new long[] {now, now};
        }
        progress[1] = now;
        drawing.put(drawer.getUUID(), progress);
        int needed = D4CConfig.remainsDrawTicks();
        if (now - progress[0] < needed) {
            // the light moves from the remains to the one who draws, and is there when the part comes out
            Vec3 light = position().lerp(drawer.position().add(0.0D, drawer.getBbHeight() * 0.6D, 0.0D),
                    (double) (now - progress[0]) / needed);
            ((ServerLevel) level()).sendParticles(D4CAddon.GOLD_LIGHT.get(), light.x, light.y, light.z,
                    3, 0.05D, 0.05D, 0.05D, 0.0D);
            return InteractionResult.CONSUME;
        }
        drawing.remove(drawer.getUUID());
        draw(drawer);
        return InteractionResult.CONSUME;
    }

    /** One random part still in the dead player's body goes to the drawer. */
    public boolean draw(ServerPlayer drawer) {
        ServerLevel level = (ServerLevel) level();
        List<ResourceLocation> open = new ArrayList<>(parts);
        ServerPlayer body = level.getServer().getPlayerList().getPlayer(owner);
        if (body != null) {
            open.retainAll(D4CSaintCorpse.absorbed(body));
        }
        while (!open.isEmpty()) {
            ResourceLocation id = open.remove(random.nextInt(open.size()));
            parts.remove(id);
            Item part = D4CSaintCorpse.part(id);
            ItemStack stack = part != null
                    ? rotp.addons.d4c.D4CCorpseEvents.takeOut(level, owner, part, drawer, blockPosition())
                    : ItemStack.EMPTY;
            if (!stack.isEmpty()) {
                rotp.addons.d4c.D4CCorpseEvents.give(drawer, stack);
                level.playSound(null, getX(), getY(), getZ(), SoundEvents.SOUL_ESCAPE.value(),
                        SoundSource.PLAYERS, 1.0F, 0.8F);
                level.sendParticles(D4CAddon.GOLD_LIGHT.get(), getX(), getY() + 0.3D, getZ(),
                        25, 0.3D, 0.3D, 0.3D, 0.03D);
                return true;
            }
        }
        parts.clear();
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
