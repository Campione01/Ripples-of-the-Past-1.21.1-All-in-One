package rotp.addons.softandwet.plunder;

import static rotp.addons.softandwet.SoftAndWetTuning.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;
import rotp.addons.softandwet.SoftAndWetAddon;
import rotp.addons.softandwet.SoftAndWetConfig;
import rotp.addons.softandwet.SoftAndWetTargets;
import rotp.addons.softandwet.SoftAndWetTargets.Kind;
import rotp.core.api.stand.StandUserSize;
import rotp.core.core.JojoMod;
import rotp.core.powersystem.playerpower.PassiveEffects;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.util.functions.JojoModUtil;

public final class PlunderContents {
    private static final String CLOUD_OWNER = "rotp_sw.gas_owner";
    private static final Codec<List<MobEffectInstance>> EFFECTS_CODEC = MobEffectInstance.CODEC.listOf();
    private static final Codec<List<CapturedSound>> SOUNDS_CODEC = CapturedSound.CODEC.listOf();

    private ItemStack item = ItemStack.EMPTY;
    private Liquid liquid = Liquid.NONE;
    private boolean freeSource;
    private boolean air;
    private int fireTicks;
    private final List<MobEffectInstance> effects = new ArrayList<>();
    private final List<CapturedSound> sounds = new ArrayList<>();

    public ItemStack item() {
        return item;
    }

    public Liquid liquid() {
        return liquid;
    }

    public boolean hasFire() {
        return fireTicks > 0;
    }

    public boolean hasAir() {
        return air;
    }

    public int gasColor() {
        return effects.isEmpty() ? 0 : PotionContents.getColor(effects);
    }

    public void takeAir() {
        air = true;
    }

    public void takeFire(LivingEntity target) {
        fireTicks = Math.min(PLUNDER_OXYGEN_FIRE_TICKS, target.getRemainingFireTicks());
        target.clearFire();
    }

    public boolean takeFire(ServerLevel level, BlockPos pos, BlockState state, LivingEntity owner) {
        if (!state.is(BlockTags.FIRE) || !edit(level, pos, state, Blocks.AIR.defaultBlockState(), owner)) {
            return false;
        }
        fireTicks = PLUNDER_OXYGEN_FIRE_TICKS;
        return true;
    }

    public boolean takeLiquid(ServerLevel level, BlockPos pos, BlockState state, LivingEntity owner) {
        FluidState fluid = state.getFluidState();
        Liquid selected = Liquid.of(fluid);
        if (selected == Liquid.NONE) {
            return false;
        }
        boolean sourceBlock = state.is(selected.block);
        BlockState replacement;
        if (sourceBlock) {
            replacement = Blocks.AIR.defaultBlockState();
        } else if (selected == Liquid.WATER && state.hasProperty(BlockStateProperties.WATERLOGGED)
                && state.getValue(BlockStateProperties.WATERLOGGED)) {
            replacement = state.setValue(BlockStateProperties.WATERLOGGED, false);
        } else {
            return false;
        }
        if (!edit(level, pos, state, replacement, owner) || !level.getFluidState(pos).isEmpty()) {
            return false;
        }

        liquid = selected;
        freeSource = sourceBlock;
        return true;
    }

    public boolean takeHeat(ServerLevel level, BlockPos pos, BlockState state, LivingEntity owner) {
        BlockState replacement;
        Liquid source = Liquid.of(state.getFluidState());
        if (source == Liquid.WATER && state.is(Blocks.WATER)) {
            replacement = Blocks.ICE.defaultBlockState();
        } else if (source == Liquid.LAVA && state.is(Blocks.LAVA)) {
            replacement = Blocks.OBSIDIAN.defaultBlockState();
        } else if (state.is(BlockTags.FIRE)) {
            replacement = Blocks.AIR.defaultBlockState();
        } else {
            return false;
        }
        return edit(level, pos, state, replacement, owner);
    }

    public boolean takeItem(Entity target, LivingEntity owner, ServerLevel level) {
        if (target instanceof ItemEntity dropped) {
            if (dropped.hasPickUpDelay() || dropped.getTarget() != null && !dropped.getTarget().equals(owner.getUUID())
                    || owner instanceof Player player && EventHooks.fireItemPickupPre(dropped, player).canPickup().isFalse()
                    || dropped.isRemoved() || dropped.getItem().isEmpty()) {
                return false;
            }
            item = dropped.getItem().copy();
            dropped.discard();
        } else if (target instanceof AbstractArrow arrow) {
            if (!arrow.inGround || arrow.shakeTime > 0 || arrow.pickup != AbstractArrow.Pickup.ALLOWED) {
                return false;
            }
            item = arrow.getPickupItem();
            if (item.isEmpty()) {
                return false;
            }
            arrow.discard();
        } else if (target instanceof Sheep sheep && sheep.readyForShearing()) {
            List<ItemStack> drops = sheep.onSheared(owner instanceof Player player ? player : null,
                    ItemStack.EMPTY, level, sheep.blockPosition());
            for (ItemStack drop : drops) {
                if (item.isEmpty()) {
                    item = drop;
                } else if (ItemStack.isSameItemSameComponents(item, drop)
                        && item.getCount() + drop.getCount() <= item.getMaxStackSize()) {
                    item.grow(drop.getCount());
                } else {
                    drop(level, sheep.position(), drop);
                }
            }
        } else if (target instanceof LivingEntity living && !(living instanceof Player)
                && !living.getMainHandItem().isEmpty()) {
            item = living.getMainHandItem().copy();
            living.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        return !item.isEmpty();
    }

    public boolean deliverItem(ServerLevel level, LivingEntity owner) {
        if (owner instanceof Player player && !item.isEmpty()) {
            item = ItemHandlerHelper.insertItemStacked(new PlayerMainInvWrapper(player.getInventory()), item, false);
        }
        return dropItem(level, owner.position());
    }

    public boolean dropItem(ServerLevel level, Vec3 position) {
        if (item.isEmpty()) {
            return true;
        }
        if (!drop(level, position, item)) {
            return false;
        }
        item = ItemStack.EMPTY;
        return true;
    }

    private static boolean drop(ServerLevel level, Vec3 position, ItemStack stack) {
        ItemEntity drop = new ItemEntity(level, position.x, position.y, position.z, stack);
        drop.setDefaultPickUpDelay();
        return level.addFreshEntity(drop);
    }

    public boolean takeGas(Entity target) {
        if (target instanceof LivingEntity living) {
            for (MobEffectInstance effect : List.copyOf(living.getActiveEffects())) {
                if (effects.size() >= PLUNDER_MAX_EFFECTS) {
                    break;
                }
                MobEffectInstance taken = PassiveEffects.ofOthers(effect);
                if (taken != null && movable(taken) && living.removeEffect(effect.getEffect())) {
                    effects.add(taken);
                }
            }
        } else if (target instanceof AreaEffectCloud cloud) {
            PotionContents potion = ((PlunderCloudAccess) cloud).softAndWet$getPotionContents();
            List<MobEffectInstance> remaining = new ArrayList<>();
            potion.potion().ifPresent(type -> {
                for (MobEffectInstance effect : type.value().getEffects()) {
                    collect(new MobEffectInstance(effect.getEffect(), effect.mapDuration(ticks -> ticks / 4),
                            effect.getAmplifier(), effect.isAmbient(), effect.isVisible(), effect.showIcon()), remaining);
                }
            });
            for (MobEffectInstance effect : potion.customEffects()) {
                collect(effect, remaining);
            }
            if (!effects.isEmpty()) {
                if (remaining.isEmpty()) {
                    cloud.discard();
                } else {
                    cloud.setPotionContents(new PotionContents(Optional.empty(), potion.customColor(), remaining));
                }
            }
        }
        return !effects.isEmpty();
    }

    private void collect(MobEffectInstance effect, List<MobEffectInstance> remaining) {
        if (effects.size() < PLUNDER_MAX_EFFECTS && movable(effect)) {
            effects.add(effect);
        } else {
            remaining.add(effect);
        }
    }

    private static boolean movable(MobEffectInstance effect) {
        return !effect.isInfiniteDuration() && effect.getEffect().unwrapKey()
                .filter(key -> JojoMod.MOD_ID.equals(key.location().getNamespace())).isEmpty();
    }

    public void capture(Holder<SoundEvent> sound, SoundSource source, float volume, float pitch,
                        boolean standHearersOnly) {
        if (sounds.size() < PLUNDER_MAX_SOUNDS) {
            sounds.add(new CapturedSound(sound, source, volume, pitch, standHearersOnly));
        }
    }

    public void replaySounds(ServerLevel level, Vec3 position) {
        if (!sounds.isEmpty()) {
            PlunderEvents.replaySounds(() -> {
                for (CapturedSound sound : sounds) {
                    if (sound.standHearersOnly()) {
                        StandUtil.playSoundToStandHearers(level, null, position,
                                sound.sound(), sound.source(), sound.volume(), sound.pitch());
                    } else {
                        level.playSound(null, position.x, position.y, position.z,
                                sound.sound(), sound.source(), sound.volume(), sound.pitch());
                    }
                }
            });
            sounds.clear();
        }
    }

    public void releaseLiquid(ServerLevel level, Vec3 position, @Nullable BlockHitResult contact,
                              @Nullable LivingEntity owner) {
        if (liquid == Liquid.NONE) {
            return;
        }
        BlockPos placement = contact != null ? contact.getBlockPos().relative(contact.getDirection())
                : SoftAndWetConfig.liquidsPlaceInAir() ? BlockPos.containing(position) : null;
        if (owner != null && placement != null) {
            BlockState state = level.getBlockState(placement);
            if (state.canBeReplaced() && !state.getFluidState().isSource()
                    && edit(level, placement, state, liquid.block.defaultBlockState(), owner)) {
                return;
            }
        }
        level.sendParticles(liquid == Liquid.WATER ? ParticleTypes.SPLASH : ParticleTypes.LAVA,
                position.x, position.y, position.z, 8, 0.25, 0.25, 0.25, 0.0);
        if (owner == null) {
            return;
        }
        double radius = PLUNDER_LIQUID_SPLASH_RADIUS * StandUserSize.stand(owner).moveSizeScale();
        AABB splash = new AABB(position, position).inflate(radius);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, splash,
                target -> target.distanceToSqr(position) <= radius * radius
                        && SoftAndWetTargets.mayAffect(owner, target, Kind.MOISTURE))) {
            if (liquid == Liquid.LAVA) {
                target.igniteForTicks(PLUNDER_LAVA_FIRE_TICKS);
            } else {
                target.clearFire();
            }
        }
    }

    public void releaseFire(ServerLevel level, @Nullable BlockHitResult contact, @Nullable LivingEntity target,
                            @Nullable LivingEntity owner) {
        if (fireTicks <= 0) {
            return;
        }
        if (target != null) {
            target.igniteForTicks(fireTicks);
        } else if (contact != null && owner != null) {
            BlockPos pos = contact.getBlockPos().relative(contact.getDirection());
            if (BaseFireBlock.canBePlacedAt(level, pos, contact.getDirection())) {
                edit(level, pos, level.getBlockState(pos), BaseFireBlock.getState(level, pos), owner);
            }
        }
    }

    public void releaseHeat(ServerLevel level, @Nullable BlockHitResult contact, @Nullable LivingEntity target,
                            @Nullable LivingEntity owner) {
        if (target != null) {
            target.igniteForTicks(PLUNDER_RELEASE_HEAT_TICKS);
        } else if (contact != null && owner != null) {
            BlockPos pos = contact.getBlockPos();
            BlockState state = level.getBlockState(pos);
            if (state.is(BlockTags.ICE) || state.is(BlockTags.SNOW)) {
                BlockState replacement = state.is(Blocks.ICE) && !level.dimensionType().ultraWarm()
                        ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                edit(level, pos, state, replacement, owner);
            }
        }
    }

    public void releaseGas(ServerLevel level, Vec3 position, @Nullable LivingEntity target,
                           @Nullable LivingEntity owner) {
        if (effects.isEmpty()) {
            return;
        }
        if (target != null) {
            for (MobEffectInstance effect : effects) {
                if (effect.getEffect().value().isInstantenous()) {
                    effect.getEffect().value().applyInstantenousEffect(owner, owner, target, effect.getAmplifier(), 0.5);
                } else {
                    target.addEffect(effect, owner);
                }
            }
            return;
        }
        AreaEffectCloud cloud = new AreaEffectCloud(level, position.x, position.y, position.z);
        cloud.setOwner(owner);
        cloud.setRadius(PLUNDER_GAS_CLOUD_RADIUS * StandUserSize.stand(owner).moveSizeScale());
        cloud.setWaitTime(0);
        cloud.setDuration(PLUNDER_GAS_CLOUD_TICKS);
        cloud.setPotionContents(new PotionContents(Optional.empty(), Optional.empty(), List.copyOf(effects)));
        CompoundTag data = cloud.getPersistentData();
        data.putBoolean(CLOUD_OWNER, true);
        level.addFreshEntity(cloud);
    }

    public static boolean isPlunderedGas(AreaEffectCloud cloud) {
        return cloud.getPersistentData().getBoolean(CLOUD_OWNER);
    }

    public static boolean mayApplyGas(AreaEffectCloud cloud, LivingEntity target) {
        LivingEntity owner = cloud.getOwner();
        return owner != null && owner.isAlive() && owner.level() == cloud.level()
                && SoftAndWetTargets.mayAffect(owner, target, Kind.GAS);
    }

    private static boolean edit(ServerLevel level, BlockPos pos, BlockState state, BlockState replacement,
                                LivingEntity owner) {
        return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.hasChunkAt(pos) && state.getDestroySpeed(level, pos) >= 0
                && JojoModUtil.canEntityDestroy(level, pos, state, owner)
                && level.setBlock(pos, replacement, Block.UPDATE_ALL);
    }

    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        if (!item.isEmpty()) {
            tag.put("CarriedItem", item.save(registries));
        }
        tag.putString("Liquid", liquid.name());
        tag.putBoolean("FreeSource", freeSource);
        tag.putBoolean("Air", air);
        tag.putInt("FireTicks", fireTicks);
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        if (!effects.isEmpty()) {
            tag.put("Effects", EFFECTS_CODEC.encodeStart(ops, effects).getOrThrow());
        }
        if (!sounds.isEmpty()) {
            tag.put("Sounds", SOUNDS_CODEC.encodeStart(ops, sounds).getOrThrow());
        }
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        item = ItemStack.parseOptional(registries, tag.getCompound("CarriedItem"));
        liquid = Liquid.fromName(tag.getString("Liquid"));
        freeSource = tag.getBoolean("FreeSource");
        air = tag.getBoolean("Air");
        fireTicks = Math.clamp(tag.getInt("FireTicks"), 0, PLUNDER_OXYGEN_FIRE_TICKS);
        effects.clear();
        sounds.clear();
        RegistryOps<Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        if (tag.contains("Effects")) {
            EFFECTS_CODEC.parse(ops, tag.get("Effects")).result()
                    .ifPresent(loaded -> loaded.stream().limit(PLUNDER_MAX_EFFECTS).forEach(effects::add));
        }
        if (tag.contains("Sounds")) {
            SOUNDS_CODEC.parse(ops, tag.get("Sounds")).result()
                    .ifPresent(loaded -> loaded.stream().limit(PLUNDER_MAX_SOUNDS).forEach(sounds::add));
        }
    }

    public enum Liquid {
        NONE(Blocks.AIR),
        WATER(Blocks.WATER),
        LAVA(Blocks.LAVA);

        private final Block block;

        Liquid(Block block) {
            this.block = block;
        }

        static Liquid of(FluidState fluid) {
            if (!fluid.isSource()) {
                return NONE;
            }
            if (fluid.is(FluidTags.WATER)) {
                return WATER;
            }
            return fluid.is(FluidTags.LAVA) ? LAVA : NONE;
        }

        public static Liquid fromName(String name) {
            return switch (name) {
                case "WATER" -> WATER;
                case "LAVA" -> LAVA;
                default -> NONE;
            };
        }
    }

    // standHearersOnly: taken from a sound for Stand users alone, and released to them alone
    private record CapturedSound(Holder<SoundEvent> sound, SoundSource source, float volume, float pitch,
                                 boolean standHearersOnly) {
        private static final Codec<SoundSource> SOURCE_CODEC = Codec.STRING.xmap(CapturedSound::sourceByName,
                SoundSource::getName);
        private static final Codec<CapturedSound> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                SoundEvent.CODEC.fieldOf("sound").forGetter(CapturedSound::sound),
                SOURCE_CODEC.fieldOf("source").forGetter(CapturedSound::source),
                Codec.FLOAT.fieldOf("volume").forGetter(CapturedSound::volume),
                Codec.FLOAT.fieldOf("pitch").forGetter(CapturedSound::pitch),
                Codec.BOOL.optionalFieldOf("standHearersOnly", false).forGetter(CapturedSound::standHearersOnly)
        ).apply(instance, CapturedSound::new));

        private static SoundSource sourceByName(String name) {
            for (SoundSource source : SoundSource.values()) {
                if (source.getName().equals(name)) {
                    return source;
                }
            }
            return SoundSource.MASTER;
        }
    }
}
