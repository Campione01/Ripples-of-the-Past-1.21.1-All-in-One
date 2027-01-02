package rotp.addons.tomboftheboom;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.core.api.stand.StandProofItems;
import rotp.core.mechanics.JojoDefinitions;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.DamageUtil;

/** Server-side iron extraction and Benjamin's projectile defense. */
public final class Iron {
    private static final TagKey<Block> BLOCKS = TagKey.create(Registries.BLOCK, TombOfTheBoomAddon.id("contains_iron"));
    private static final TagKey<Block> SAND =
            TagKey.create(Registries.BLOCK, TombOfTheBoomAddon.id("totb_iron_sand_terrain"));
    private static final TagKey<Item> ITEMS = TagKey.create(Registries.ITEM, TombOfTheBoomAddon.id("contains_iron"));
    private static final TagKey<EntityType<?>> BODIES =
            TagKey.create(Registries.ENTITY_TYPE, TombOfTheBoomAddon.id("contains_iron"));
    public static final ResourceKey<DamageType> ABSORB =
            ResourceKey.create(Registries.DAMAGE_TYPE, TombOfTheBoomAddon.id("absorb"));

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, TombOfTheBoomAddon.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Grinding>> GRINDING =
            ATTACHMENTS.register("disassemble_ticks", () -> AttachmentType.builder(Grinding::new).build());

    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Terrain>> TERRAIN =
            ATTACHMENTS.register("iron_terrain", () -> AttachmentType.builder(Terrain::new).build());

    private Iron() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static boolean metal(BlockState state) {
        // The original block tag also lists sand and gravel as extraction sources.
        return state.is(BLOCKS) && !state.is(SAND);
    }

    public static boolean metal(ItemStack stack) {
        return !stack.isEmpty() && !StandProofItems.isProtected(stack) && (stack.is(ITEMS)
                || stack.getItem() instanceof BlockItem block && metal(block.getBlock().defaultBlockState()));
    }

    public static boolean metal(Projectile shot) {
        // Iron sand is iron to a shell or a guard (contains_iron). Only the field's steering leaves it out.
        if (Magnetism.biological(shot)) return false;
        // Spin's steel, wrecking and improvised stone balls all use the same entity type.
        if (shot instanceof AbstractArrow arrow) {
            return metal(arrow.getPickupItemStackOrigin());
        }
        if (shot instanceof ItemSupplier carrier) {
            ItemStack stack = carrier.getItem();
            if (!stack.isEmpty()) {
                return metal(stack);
            }
        }
        return shot.getType().is(BODIES);
    }

    public static int armorPieces(LivingEntity target) {
        int count = metalArmor(target.getItemBySlot(EquipmentSlot.BODY)) ? 1 : 0;
        for (ItemStack piece : target.getArmorSlots()) {
            if (metalArmor(piece)) count++;
        }
        return count;
    }

    private static boolean metalArmor(ItemStack piece) {
        return piece.getItem() instanceof ArmorItem && metal(piece);
    }

    public static boolean armored(LivingEntity target) {
        return target.getType().is(BODIES) || armorPieces(target) > 0;
    }

    /** Nearby sources are shared by the caster's coatings and held absorption. Never load terrain for a cast. */
    static Terrain terrain(ServerLevel level, LivingEntity entity) {
        Terrain sample = entity.getData(TERRAIN.get());
        BlockPos center = entity.blockPosition();
        long now = level.getGameTime();
        int radius = IronConfig.radius.get();
        if (center.equals(sample.center) && sample.dimension == level.dimension()
                && sample.radius == radius && now < sample.refresh) return sample;
        sample.center = center;
        sample.dimension = level.dimension();
        sample.radius = radius;
        sample.refresh = now + IronConfig.refreshTicks.get();
        sample.count = 0;
        sample.nearest = null;
        BlockPos min = center.offset(-radius, -radius, -radius);
        BlockPos max = center.offset(radius, radius, radius);
        for (int x = min.getX() >> 4; x <= (max.getX() >> 4); x++) {
            for (int z = min.getZ() >> 4; z <= (max.getZ() >> 4); z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk != null) sample.countSources(chunk, min, max);
            }
        }
        return sample;
    }

    static final class Terrain {
        private ResourceKey<Level> dimension;
        private BlockPos center;
        private long refresh;
        private int radius;
        private int count;
        private BlockPos nearest;

        private void countSources(LevelChunk chunk, BlockPos min, BlockPos max) {
            var bounds = chunk.getPos();
            int x0 = Math.max(min.getX(), bounds.getMinBlockX());
            int x1 = Math.min(max.getX(), bounds.getMaxBlockX());
            int z0 = Math.max(min.getZ(), bounds.getMinBlockZ());
            int z1 = Math.min(max.getZ(), bounds.getMaxBlockZ());
            for (BlockPos pos : BlockPos.betweenClosed(x0, min.getY(), z0, x1, max.getY(), z1)) {
                double distance = center.distSqr(pos);
                if (distance > radius * radius) continue;
                BlockState state = chunk.getBlockState(pos);
                if (!state.is(SAND) && !state.is(BLOCKS)) continue;
                count++;
                if (nearest == null || distance < center.distSqr(nearest)) nearest = pos.immutable();
            }
        }

        boolean rich() { return count > 0; }

        double density() {
            return IronConfig.density.get() * Math.sqrt(count) / (radius * radius * radius);
        }

        void lift(ServerLevel level, LivingEntity user) {
            if (nearest == null || !level.hasChunkAt(nearest)) return;
            Vec3 from = Vec3.atBottomCenterOf(nearest.above());
            StandEntity stand = StandPower.get(user).getSummonedStandEntity();
            Vec3 to = (stand != null ? stand : user).getBoundingBox().getCenter();
            stream(level, from, to);
            level.playSound(null, nearest, SoundEvents.SAND_STEP, SoundSource.PLAYERS, 0.25F, 1.25F);
        }
    }

    /**
     * The aimed being first, the offhand only without one, down to its last point of durability. A living target yields
     * iron only when the drain deals damage.
     */
    public static boolean absorb(LivingEntity user, @Nullable LivingEntity target, @Nullable BlockPos block, int heldTicks) {
        if (heldTicks < 0 || !(user.level() instanceof ServerLevel level)
                || !user.isAlive() || !TombOfTheBoomAddon.hasStand(user)) return false;
        StandPower power = StandPower.get(user);
        StandEntity stand = power.getSummonedStandEntity();
        if (stand == null || !stand.isAlive()) return false;

        ItemStack offhand = user.getOffhandItem();
        Vec3 eye = (stand.isManuallyControlled() ? stand : user).getEyePosition();
        double reach = TombCombat.reach(user, IronConfig.reach());
        Vec3 source;
        double gain;
        double experience;
        boolean localSource = false;
        if (target != null) {
            if (target == user || target instanceof StandEntity || target.level() != level || !target.isAlive()
                    || target.getBoundingBox().distanceToSqr(eye) > reach * reach || !stand.canAttackEntity(target)
                    || TombCombat.protectedFromMob(user, target)
                    || !armored(target) && !JojoDefinitions.canBleed(target)) {
                return false;
            }
            source = target.getBoundingBox().getCenter();
            DamageSource drain = DamageUtil.make(level, ABSORB, stand, user);
            if (!drainVictim(target, drain)) return false;
            gain = IronConfig.entityGain.get();
            experience = gain * IronConfig.absorbXp.get();
        }
        else if (metal(offhand) && !onLastDurability(offhand)) {
            if (power.getStamina() >= power.getMaxStamina()) return false;
            source = user.getBoundingBox().getCenter();
            gain = IronConfig.offhandGain.get();
            experience = IronConfig.itemXp.get();
            if (offhand.isDamageableItem()) {
                double rarity = switch (offhand.getRarity()) {
                    case UNCOMMON -> IronConfig.uncommon.get();
                    case RARE -> IronConfig.rare.get();
                    case EPIC -> IronConfig.epic.get();
                    default -> 1.0;
                };
                int wear = Math.min(IronConfig.durability.get(), durabilityLeft(offhand) - 1);
                experience = wear * rarity * IronConfig.toolXp.get();
                offhand.hurtAndBreak(wear, user, EquipmentSlot.OFFHAND);
            }
        }
        else if (block != null && new AABB(block).distanceToSqr(eye) <= reach * reach && level.hasChunkAt(block)) {
            // Terrain is free and endless; at full stamina it would only farm experience.
            if (power.getStamina() >= power.getMaxStamina()) return false;
            BlockState state = level.getBlockState(block);
            if (state.is(SAND)) gain = IronConfig.sandGain.get();
            else if (metal(state)) gain = IronConfig.ironGain.get();
            else return false;
            experience = gain * IronConfig.absorbXp.get();
            source = Vec3.atCenterOf(block);
            int radius = IronConfig.radius.get();
            localSource = user.blockPosition().distSqr(block) <= radius * radius;
        }
        else return false;

        if (localSource || terrain(level, user).rich()) gain *= 1 + IronConfig.absorptionBonus.get();
        power.setStamina(power.getStamina() + (float) gain);
        power.addExp((float) experience);
        if (heldTicks % 3 == 0) stream(level, source, stand.getBoundingBox().getCenter());
        if (heldTicks % 10 == 0) {
            level.playSound(null, stand.blockPosition(), SoundEvents.SAND_STEP, SoundSource.PLAYERS, 0.45F, 0.75F);
        }
        return true;
    }

    private static int durabilityLeft(ItemStack stack) {
        return stack.getMaxDamage() - stack.getDamageValue();
    }

    private static boolean onLastDurability(ItemStack stack) {
        return stack.isDamageableItem() && durabilityLeft(stack) <= 1;
    }

    private static boolean drainVictim(LivingEntity target, DamageSource drain) {
        float damage = IronConfig.drainDamage.get().floatValue();
        if (damage <= 0 || target.isInvulnerableTo(drain)) return false;
        float health = target.getHealth();
        float absorption = target.getAbsorptionAmount();
        // Vanilla can accept a hit even when resistance cancels all of its damage.
        return target.hurt(drain, damage)
                && (target.getHealth() < health || target.getAbsorptionAmount() < absorption);
    }

    static void stream(ServerLevel level, Vec3 source, Vec3 end) {
        for (int step = 0; step < 6; step++) {
            Vec3 point = source.lerp(end, step / 6.0);
            level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), point.x, point.y, point.z, 1, 0.06, 0.06, 0.06, 0.01);
        }
    }

    /** One projectile can only yield one shaving per server tick, even inside overlapping guards. */
    public static boolean grind(LivingEntity user) {
        if (!(user.level() instanceof ServerLevel level) || !user.isAlive() || !TombOfTheBoomAddon.hasStand(user)) {
            return false;
        }
        StandPower power = StandPower.get(user);
        StandEntity stand = power != null ? power.getSummonedStandEntity() : null;
        if (stand == null || !stand.isAlive()) {
            return false;
        }
        double radius = stand.getEffectiveRange() * IronConfig.guardRangeFactor.get();
        Vec3 center = stand.getBoundingBox().getCenter();
        long now = level.getGameTime();
        int count = 0;
        for (Projectile shot : level.getEntitiesOfClass(Projectile.class, stand.getBoundingBox().inflate(radius))) {
            if (!shot.isAlive() || shot.getOwner() == user || shot.getOwner() == stand
                    || shot.getOwner() instanceof LivingEntity shooter && TombCombat.protectedFromMob(user, shooter)
                    || shot.distanceToSqr(center) > radius * radius || !metal(shot)) {
                continue;
            }
            Grinding progress = shot.getData(GRINDING.get());
            if (progress.lastTick == now) {
                continue;
            }
            Vec3 velocity = shot.getDeltaMovement();
            if (progress.lastTick != now - 1) {
                // Once caught, a projectile no longer needs enough speed to enter the guard.
                Vec3 inward = user.getBoundingBox().getCenter().subtract(shot.position()).normalize();
                if (velocity.dot(inward) <= IronConfig.approachSpeed.get()) continue;
                progress.ticks = 0;
            }
            progress.lastTick = now;
            shot.setDeltaMovement(velocity.scale(IronConfig.grindSpeed.get() / Math.max(1.0, velocity.length())));
            shot.hurtMarked = true;
            count++;
            boolean finished = ++progress.ticks >= IronConfig.grindTicks.get();
            if (progress.ticks == 1 || finished) {
                level.playSound(null, shot.blockPosition(), SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS,
                        0.4F, finished ? 1.3F : 0.9F);
            }
            level.sendParticles(TombOfTheBoomAddon.IRON_SAND.get(), shot.getX(), shot.getY(), shot.getZ(),
                    finished ? 12 : 2, 0.12, 0.12, 0.12, 0.04);
            if (finished) {
                shot.discard();
            }
        }
        if (count > 0) {
            power.setStamina(power.getStamina() + count * IronConfig.grindGain.get().floatValue());
        }
        return count > 0;
    }

    private static final class Grinding {
        private long lastTick = Long.MIN_VALUE;
        private int ticks;
    }
}
