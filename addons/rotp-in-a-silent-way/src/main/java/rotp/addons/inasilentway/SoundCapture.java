package rotp.addons.inasilentway;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.windcharge.AbstractWindCharge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.UseItemOnBlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import rotp.core.powersystem.standpower.StandDamageContext;

/** Only original world actions teach sounds. Replaying a glyph does not teach it. */
@EventBusSubscriber(modid = InASilentWayAddon.MOD_ID)
public final class SoundCapture {
    private SoundCapture() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void useBlock(UseItemOnBlockEvent event) {
        Player player = event.getPlayer();
        if (event.getUsePhase() != UseItemOnBlockEvent.UsePhase.BLOCK || player == null || !listens(player)) {
            return;
        }
        if (event.getItemStack().is(ItemTags.CREEPER_IGNITERS)) {
            SoundBank.get(player).harvest(SoundKind.BURN);
        } else if (event.getItemStack().is(Items.BUCKET)) {
            SoundBank.get(player).harvest(SoundKind.FREEZE);
        }
    }

    @SubscribeEvent
    public static void melee(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        // Stand punches inspect the held item themselves. Never count their linked hit a second time.
        if (event.getNewDamage() > 0 && source.isDirect() && source.getDirectEntity() instanceof LivingEntity user
                && (source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                    || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))
                && StandDamageContext.attackerOf(source) == null) {
            weapon(user, source.getWeaponItem());
        }
    }

    public static void weapon(LivingEntity user, ItemStack stack) {
        if (stack == null || stack.isEmpty() || !listens(user)) {
            return;
        }
        var enchantments = user.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        if (enchantments.getHolder(Enchantments.FIRE_ASPECT).filter(e -> stack.getEnchantmentLevel(e) > 0).isPresent()) {
            SoundBank.get(user).harvest(SoundKind.BURN);
        }
        if (stack.is(ItemTags.MACE_ENCHANTABLE)) {
            SoundBank.get(user).harvest(SoundKind.MACE);
        } else if (stack.is(ItemTags.SWORDS)) {
            SoundBank.get(user).harvest(SoundKind.CUT);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void worldSound(PlayLevelSoundEvent.AtPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getSound() == null || event.getNewVolume() <= 0) return;
        var sound = event.getSound().value();
        if (sound == SoundEvents.PLAYER_ATTACK_SWEEP || sound == SoundEvents.ARROW_SHOOT) {
            nearby(level, around(event.getPosition(), 5), SoundKind.WHOOSH);
        } else if (sound == SoundEvents.PISTON_EXTEND) {
            BlockPos pos = BlockPos.containing(event.getPosition());
            var piston = level.getBlockState(pos);
            if (piston.getBlock() instanceof PistonBaseBlock && piston.getValue(PistonBaseBlock.EXTENDED)) {
                witness(level, event.getPosition(), SoundKind.THRUST);
            }
        } else if (sound == SoundEvents.BELL_RESONATE) {
            BlockPos pos = BlockPos.containing(event.getPosition());
            if (level.getBlockState(pos).is(Blocks.BELL) && level.isRaided(pos)) {
                witness(level, event.getPosition(), SoundKind.RESONATE);
            }
        }
    }

    // These sounds come from block physics or client level events, not a server sound packet.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void surface(VanillaGameEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var state = event.getContext().affectedState();
        if (state == null) return;
        if (event.getVanillaEvent().is(GameEvent.HIT_GROUND) && state.is(Blocks.SLIME_BLOCK)) {
            Entity falling = event.getCause();
            if (falling != null && !falling.isSuppressingBounce() && falling.getDeltaMovement().y < 0) {
                witness(level, event.getEventPosition(), SoundKind.SPRING);
            }
        } else if (event.getVanillaEvent().is(GameEvent.BLOCK_DESTROY)
                && (state.is(Tags.Blocks.GLASS_BLOCKS) || state.is(Tags.Blocks.GLASS_PANES))) {
            witness(level, event.getEventPosition(), SoundKind.SHATTER);
        }
    }

    @SubscribeEvent
    public static void landed(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof FallingBlockEntity falling) || !(event.getLevel() instanceof ServerLevel level)
                || falling.getRemovalReason() != Entity.RemovalReason.DISCARDED || !falling.onGround() || falling.isSilent()) return;
        var state = falling.getBlockState();
        BlockPos pos = falling.blockPosition();
        if (state.is(Blocks.POINTED_DRIPSTONE) && state.getValue(PointedDripstoneBlock.TIP_DIRECTION) == Direction.DOWN) {
            witness(level, Vec3.atCenterOf(pos), SoundKind.PIERCE);
        } else if (state.is(BlockTags.ANVIL) && level.getBlockState(pos).is(BlockTags.ANVIL)) {
            witness(level, Vec3.atCenterOf(pos), SoundKind.CRUSH);
        }
    }

    private static void witness(ServerLevel level, Vec3 source, SoundKind kind) {
        BlockPos origin = BlockPos.containing(source);
        for (LivingEntity user : level.getEntitiesOfClass(LivingEntity.class, around(source, 5), SoundCapture::listens)) {
            Vec3 eyes = user.getEyePosition();
            SoundBank bank = SoundBank.get(user);
            if (bank.has(kind) || eyes.distanceToSqr(source) > 25) continue;
            var hit = level.clip(new ClipContext(eyes, source, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
            boolean visible = hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(origin);
            if (!visible && kind == SoundKind.THRUST) {
                // A viewer on the pushing side sees the moving head first.
                visible = hit.getBlockPos().equals(origin.relative(level.getBlockState(origin).getValue(PistonBaseBlock.FACING)));
            }
            if (visible) bank.harvest(kind);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void wind(ProjectileImpactEvent event) {
        if (event.getProjectile() instanceof AbstractWindCharge charge) {
            nearby(charge.level(), around(charge.position(), 5), SoundKind.WIND_CHARGE);
        }
    }

    @SubscribeEvent
    public static void explosion(ExplosionEvent.Detonate event) {
        var sound = event.getExplosion().getExplosionSound();
        if (sound != null && sound.is(SoundEvents.GENERIC_EXPLODE)) {
            nearby(event.getLevel(), around(event.getExplosion().center(), 5), SoundKind.BOOM);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void lightning(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof LightningBolt bolt && !event.loadedFromDisk()) {
            nearby(event.getLevel(), around(bolt.position(), 50), SoundKind.LIGHTNING);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void shriek(VanillaGameEvent event) {
        if (event.getVanillaEvent().is(GameEvent.SHRIEK)) {
            AABB block = new AABB(BlockPos.containing(event.getEventPosition()));
            nearby(event.getLevel(), block.inflate(5), SoundKind.SHRIEKER);
        }
    }

    @SubscribeEvent
    public static void curse(MobEffectEvent.Added event) {
        // Vanilla already checks range and eligible players before applying the elder's curse.
        if (event.getEffectSource() instanceof ElderGuardian && event.getEntity() instanceof Player player
                && event.getEffectInstance().is(MobEffects.DIG_SLOWDOWN)
                && !event.getEffectInstance().isAmbient() && listens(player)) {
            SoundBank.get(player).harvest(SoundKind.ELDER_GUARDIAN);
        }
    }

    private static AABB around(Vec3 pos, double radius) {
        return new AABB(pos, pos).inflate(radius);
    }

    private static void nearby(Level level, AABB area, SoundKind kind) {
        if (level instanceof ServerLevel server) {
            for (LivingEntity user : server.getEntitiesOfClass(LivingEntity.class, area, SoundCapture::listens)) {
                SoundBank.get(user).harvest(kind);
            }
        }
    }

    private static boolean listens(LivingEntity user) {
        return user != null && user.level() instanceof ServerLevel && user.isAlive() && !user.isSpectator()
                && InASilentWayAddon.isUser(user);
    }
}
