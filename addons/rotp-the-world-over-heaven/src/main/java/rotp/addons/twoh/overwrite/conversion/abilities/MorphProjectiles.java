package rotp.addons.twoh.overwrite.conversion.abilities;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.entity.projectile.windcharge.WindCharge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.overwrite.FormTrials;
import rotp.core.api.entity.TargetContacts;
import rotp.core.api.world.FinishedChunks;

final class MorphProjectiles {
    private static final double GHAST_MUZZLE_OFFSET = 1.75;
    private static final double SHULKER_TARGET_RANGE = 16.0;

    private MorphProjectiles() {}

    static boolean cast(MorphAbilityContext context, MorphAbilitySpec spec) {
        ResourceLocation projectile = ResourceLocation.tryParse(spec.text("projectile", ""));
        if (projectile == null) {
            return false;
        }
        if (!ResourceLocation.DEFAULT_NAMESPACE.equals(projectile.getNamespace())) {
            return other(context, spec, projectile);
        }
        return switch (projectile.getPath()) {
            case "small_fireball" -> smallFireballs(context, spec);
            case "fireball", "large_fireball" -> largeFireball(context, spec);
            case "wither_skull" -> witherSkull(context, spec);
            case "snowball" -> shoot(context, spec, new Snowball(context.level(), context.player()), 1.6);
            case "llama_spit" -> llamaSpit(context, spec);
            case "wind_charge" -> windCharge(context, spec);
            case "potion", "splash_potion" -> splashPotion(context, spec);
            case "arrow" -> arrow(context, spec, false);
            case "tipped_arrow" -> arrow(context, spec, true);
            case "shulker_bullet" -> shulkerBullet(context, spec);
            case "dragon_fireball" -> spawn(context,
                    new DragonFireball(context.level(), context.player(), context.direction()), Vec3.ZERO);
            default -> other(context, spec, projectile);
        };
    }

    /** Any other registered projectile, as its kind makes it. */
    private static boolean other(MorphAbilityContext context, MorphAbilitySpec spec, ResourceLocation id) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        // The sample tells whether its mod can make one at all.
        if (type == null || !(FormTrials.sample(type, context.level().getServer().overworld()) instanceof Projectile)
                || !(type.create(context.level()) instanceof Projectile projectile)) {
            return false;
        }
        projectile.setOwner(context.player());
        if (projectile instanceof AbstractArrow arrow) {
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        }
        return shoot(context, spec, projectile, 1.5);
    }

    private static boolean smallFireballs(MorphAbilityContext context, MorphAbilitySpec spec) {
        int count = spec.integer("count", 1);
        int interval = spec.integer("interval", 0);
        double spread = spec.number("spread", 0.0);
        if (count < 1 || interval < 0 || (long) (count - 1) * interval > Integer.MAX_VALUE
                || !smallFireball(context, spread)) {
            return false;
        }
        for (int shot = 1; shot < count; shot++) {
            int delay = shot * interval;
            if (delay == 0) {
                smallFireball(context, spread);
            } else {
                context.after(delay, () -> smallFireball(context, spread));
            }
        }
        return true;
    }

    private static boolean smallFireball(MorphAbilityContext context, double spread) {
        Vec3 direction = context.direction();
        var random = context.player().getRandom();
        Vec3 scattered = new Vec3(random.triangle(direction.x, spread), direction.y,
                random.triangle(direction.z, spread));
        return spawn(context, new SmallFireball(context.level(), context.player(), scattered), Vec3.ZERO);
    }

    private static boolean largeFireball(MorphAbilityContext context, MorphAbilitySpec spec) {
        Vec3 direction = context.direction();
        var fireball = new LargeFireball(context.level(), context.player(), direction,
                spec.integer("explosion_power", 1));
        return spawn(context, fireball, direction.scale(GHAST_MUZZLE_OFFSET));
    }

    private static boolean witherSkull(MorphAbilityContext context, MorphAbilitySpec spec) {
        var skull = new WitherSkull(context.level(), context.player(), context.direction());
        skull.setDangerous(context.player().getRandom().nextDouble() < spec.number("blue_chance", 0.05));
        return spawn(context, skull, Vec3.ZERO);
    }

    private static boolean llamaSpit(MorphAbilityContext context, MorphAbilitySpec spec) {
        var spit = new LlamaSpit(EntityType.LLAMA_SPIT, context.level());
        spit.setOwner(context.player());
        return shoot(context, spec, spit, 1.5);
    }

    private static boolean windCharge(MorphAbilityContext context, MorphAbilitySpec spec) {
        Vec3 eye = context.player().getEyePosition();
        var charge = new WindCharge(context.player(), context.level(), eye.x, eye.y, eye.z);
        return shoot(context, spec, charge, 1.5);
    }

    private static boolean shoot(MorphAbilityContext context, MorphAbilitySpec spec,
            Projectile projectile, double defaultPower) {
        Vec3 direction = context.direction();
        projectile.shoot(direction.x, direction.y, direction.z, (float) spec.number("power", defaultPower),
                (float) spec.number("spread", 0.0));
        return spawn(context, projectile, Vec3.ZERO);
    }

    private static boolean arrow(MorphAbilityContext context, MorphAbilitySpec spec, boolean tipped) {
        ItemStack ammunition = new ItemStack(tipped ? Items.TIPPED_ARROW : Items.ARROW);
        if (tipped) {
            Holder<Potion> potion = potion(spec, "");
            if (potion == null) {
                return false;
            }
            ammunition.set(DataComponents.POTION_CONTENTS, arrowPotion(potion));
        }
        // Mob-arrow construction takes the attack-strength factor. Launch speed is set by shoot.
        AbstractArrow arrow = ProjectileUtil.getMobArrow(context.player(), ammunition, 1.0F, null);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        return shoot(context, spec, arrow, 1.6);
    }

    private static PotionContents arrowPotion(Holder<Potion> potion) {
        // Stray and Bogged use custom effects. Arrow impact scales base-potion durations down to one eighth.
        if (potion.is(Potions.SLOWNESS)) {
            return PotionContents.EMPTY.withEffectAdded(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600));
        }
        if (potion.is(Potions.POISON)) {
            return PotionContents.EMPTY.withEffectAdded(new MobEffectInstance(MobEffects.POISON, 100));
        }
        return new PotionContents(potion);
    }

    private static boolean shulkerBullet(MorphAbilityContext context, MorphAbilitySpec spec) {
        double range = Math.min(spec.number("range", SHULKER_TARGET_RANGE), SHULKER_TARGET_RANGE);
        if (range <= 0.0) {
            return false;
        }
        // Native tracking requires a target even when needs_target is omitted.
        var target = context.attackTarget(range, false);
        if (target == null) {
            return false;
        }
        ServerLevel level = context.level();
        ServerPlayer player = context.player();
        Vec3 origin = player.getBoundingBox().getCenter();
        AABB bounds = EntityType.SHULKER_BULLET.getDimensions().makeBoundingBox(origin);
        if (!canSpawn(level, null, bounds)) {
            return false;
        }
        // The transformed player uses the floor attachment axis of a standing shulker.
        return level.addFreshEntity(target.contact() == target.owner()
                ? new ShulkerBullet(level, player, target.owner(), Direction.Axis.Y)
                : new PartBullet(level, player, target));
    }

    private static final class PartBullet extends ShulkerBullet {
        private final MorphAbilityContext.AttackTarget target;

        PartBullet(ServerLevel level, ServerPlayer owner, MorphAbilityContext.AttackTarget target) {
            super(level, owner, target.contact(), Direction.Axis.Y);
            this.target = target;
        }

        @Override
        public void tick() {
            // Unregistering a multipart body can leave the detached part itself unmarked.
            if (target.owner().level() != level() || !target.present()) {
                discard();
                return;
            }
            super.tick();
        }

        @Override
        protected void onHitEntity(EntityHitResult hit) {
            Entity contact = hit.getEntity();
            if (!(TargetContacts.owner(contact) instanceof LivingEntity body) || contact == body) {
                super.onHitEntity(hit);
                return;
            }
            // Vanilla hurts the limb but checks the limb itself for levitation.
            var shooter = getOwner() instanceof LivingEntity living ? living : null;
            var source = damageSources().mobProjectile(this, shooter);
            if (contact.hurt(source, 4.0F) && level() instanceof ServerLevel server) {
                EnchantmentHelper.doPostAttackEffects(server, body, source);
                body.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 200), shooter == null ? this : shooter);
            }
        }
    }

    private static boolean splashPotion(MorphAbilityContext context, MorphAbilitySpec spec) {
        ServerPlayer player = context.player();
        Holder<Potion> potion;
        Vec3 direction = context.direction();
        if (spec.flag("witch_dynamic", false)) {
            if (player.getHealth() < player.getMaxHealth() * 0.5F) {
                Potions.HEALING.value().getEffects().forEach(effect -> effect.getEffect().value()
                        .applyInstantenousEffect(player, player, player, effect.getAmplifier(), 1.0));
                return true;
            }
            var hit = context.attackTarget(10.0, false);
            if (hit != null) {
                LivingEntity target = hit.owner();
                Vec3 lead = hit.contact().getDeltaMovement();
                Vec3 aim = hit.aimPoint();
                Vec3 displacement = new Vec3(aim.x + lead.x - player.getX(),
                        aim.y - 1.1 - player.getY(), aim.z + lead.z - player.getZ());
                double horizontal = displacement.horizontalDistance();
                potion = witchAttackPotion(player, target, horizontal);
                direction = displacement.add(0.0, horizontal * 0.2, 0.0);
            } else {
                potion = Potions.HARMING;
            }
        } else {
            potion = potion(spec, "harming");
            if (potion == null) {
                return false;
            }
        }

        var thrown = new ThrownPotion(context.level(), player);
        if (spec.flag("witch_dynamic", false)) MorphPartImpacts.mark(thrown);
        thrown.setItem(PotionContents.createItemStack(Items.SPLASH_POTION, potion));
        thrown.shoot(direction.x, direction.y, direction.z, (float) spec.number("power", 0.75),
                (float) spec.number("spread", 8.0));
        return spawn(context, thrown, Vec3.ZERO);
    }

    private static Holder<Potion> witchAttackPotion(ServerPlayer player, LivingEntity target, double distance) {
        if (distance >= 8.0 && !target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)) {
            return Potions.SLOWNESS;
        }
        if (target.getHealth() >= 8.0F && !target.hasEffect(MobEffects.POISON)) {
            return Potions.POISON;
        }
        if (distance <= 3.0 && !target.hasEffect(MobEffects.WEAKNESS) && player.getRandom().nextFloat() < 0.25F) {
            return Potions.WEAKNESS;
        }
        return Potions.HARMING;
    }

    @Nullable
    private static Holder<Potion> potion(MorphAbilitySpec spec, String fallback) {
        ResourceLocation id = ResourceLocation.tryParse(spec.text("potion", fallback));
        return id == null ? null : BuiltInRegistries.POTION.getHolder(id).orElse(null);
    }

    private static boolean spawn(MorphAbilityContext context, Projectile projectile, Vec3 offset) {
        ServerLevel level = context.level();
        Vec3 eye = context.player().getEyePosition();
        projectile.setPos(eye.x, eye.y, eye.z);
        AABB sweep = projectile.getBoundingBox().expandTowards(offset);
        // Check the whole muzzle sweep before reading collision shapes. A clear endpoint can be past a wall.
        if (!canSpawn(level, projectile, sweep)) {
            return false;
        }
        Vec3 muzzle = eye.add(offset);
        projectile.setPos(muzzle.x, muzzle.y, muzzle.z);
        return level.addFreshEntity(projectile);
    }

    private static boolean canSpawn(ServerLevel level, @Nullable Projectile projectile, AABB bounds) {
        return bounds.minY >= level.getMinBuildHeight() && bounds.maxY <= level.getMaxBuildHeight()
                && level.getWorldBorder().isWithinBounds(bounds)
                && FinishedChunks.areReady(level, BlockPos.containing(bounds.minX - 1, bounds.minY, bounds.minZ - 1),
                        BlockPos.containing(bounds.maxX + 1, bounds.maxY, bounds.maxZ + 1))
                && level.noBlockCollision(projectile, bounds);
    }
}
