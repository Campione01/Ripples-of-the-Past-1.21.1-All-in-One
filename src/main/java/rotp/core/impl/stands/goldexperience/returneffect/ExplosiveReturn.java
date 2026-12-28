package rotp.core.impl.stands.goldexperience.returneffect;

import java.util.HashSet;
import java.util.Set;

import javax.annotation.Nullable;

import rotp.core.core.JojoMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.extensions.IBlockExtension;
import net.neoforged.neoforge.event.level.ExplosionEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class ExplosiveReturn {
    private static final ClassValue<Boolean> IGNITES = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("onCaughtFire", BlockState.class, Level.class, BlockPos.class,
                        Direction.class, LivingEntity.class).getDeclaringClass() != IBlockExtension.class;
            } catch (NoSuchMethodException ignored) {
                return false;
            }
        }
    };
    private static final ThreadLocal<Detonation> DETONATION = new ThreadLocal<>();

    private ExplosiveReturn() {}

    static boolean matches(ItemStack stack) {
        return stack.is(Items.END_CRYSTAL) || stack.is(Items.TNT_MINECART)
                || stack.getItem() instanceof BlockItem block && IGNITES.get(block.getBlock().getClass());
    }

    @Nullable
    static ItemStack detonate(ReturnContext context, ItemStack stack) {
        if (!context.permits(context.pos(), stack)) {
            return null;
        }
        Detonation previous = DETONATION.get();
        Detonation current = new Detonation(context);
        DETONATION.set(current);
        try {
            var level = context.level();
            var pos = context.origin();
            if (stack.is(Items.TNT)) {
                PrimedTnt tnt = new PrimedTnt(level, pos.x, pos.y, pos.z, context.creator());
                tnt.explode();
            } else if (stack.is(Items.END_CRYSTAL)) {
                EndCrystal crystal = new EndCrystal(level, pos.x, pos.y, pos.z);
                explode(context, crystal, 6.0F, Level.ExplosionInteraction.BLOCK);
            } else if (stack.is(Items.TNT_MINECART)) {
                MinecartTNT cart = new MinecartTNT(level, pos.x, pos.y, pos.z);
                explode(context, cart, 4.0F, Level.ExplosionInteraction.TNT);
            } else if (stack.getItem() instanceof BlockItem item) {
                catchFire(context, stack, item.getBlock().defaultBlockState());
            }
            return current.detonated ? ItemStack.EMPTY : null;
        } finally {
            if (previous == null) {
                DETONATION.remove();
            } else {
                DETONATION.set(previous);
            }
        }
    }

    private static void explode(ReturnContext context, Entity source, float power, Level.ExplosionInteraction kind) {
        var level = context.level();
        level.explode(source, level.damageSources().explosion(source, context.creator()), null,
                context.origin(), power, false, kind);
    }

    private static void catchFire(ReturnContext context, ItemStack stack, BlockState state) {
        var level = context.level();
        BlockPos pos = context.pos();
        if (!level.isEmptyBlock(pos) || !context.place(pos, stack, () -> level.setBlock(pos, state, Block.UPDATE_CLIENTS))) {
            return;
        }
        AABB area = new AABB(pos).inflate(2);
        Set<PrimedTnt> existing = new HashSet<>(level.getEntitiesOfClass(PrimedTnt.class, area));
        try {
            state.getBlock().onCaughtFire(state, level, pos, Direction.UP, context.creator());
        } finally {
            if (level.getBlockState(pos).is(state.getBlock())) {
                level.removeBlock(pos, false);
            }
        }
        for (PrimedTnt tnt : level.getEntitiesOfClass(PrimedTnt.class, area, entity -> !existing.contains(entity))) {
            tnt.explode();
            tnt.discard();
        }
    }

    @SubscribeEvent
    public static void onDetonate(ExplosionEvent.Detonate event) {
        Detonation active = DETONATION.get();
        if (active != null && event.getLevel() == active.context.level()
                && event.getExplosion().center().distanceToSqr(active.context.origin()) < 4.0D) {
            rotp.core.api.stand.StandBlockBreaking.attribute(event.getExplosion(), active.context.creator());
            event.getAffectedEntities().remove(active.context.lifeform());
            active.detonated = true;
        }
    }

    private static final class Detonation {
        private final ReturnContext context;
        private boolean detonated;

        private Detonation(ReturnContext context) {
            this.context = context;
        }
    }
}
