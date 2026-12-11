package rotp.addons.twoh;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.core.api.history.SilentBlocks;
import rotp.core.util.functions.JojoModUtil;

/** Single-target object writes share the same silent block rules as the black hole. */
final class ObjectErasure {
    private static final TagKey<Block> IMMUNE = TagKey.create(Registries.BLOCK, TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final TagKey<EntityType<?>> IMMUNE_ENTITIES =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));

    private ObjectErasure() {}

    static TwohOverwriteRuntime.Check quote(ServerPlayer actor, Resolution target) {
        if (target.code() != Code.OK) {
            return new TwohOverwriteRuntime.Check(target.code(), 0);
        }
        var formula = new OverwriteCost(OverwriteDefinitions.current().tuning());
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER);
        var entity = target.entity();
        if (entity != null) {
            if (entity.getType().is(IMMUNE_ENTITIES)) {
                return new TwohOverwriteRuntime.Check(Code.IMMUNE, 0);
            }
            if (entity.getSelfAndPassengers().anyMatch(Player.class::isInstance)) {
                return new TwohOverwriteRuntime.Check(Code.NO_PERMISSION, 0);
            }
            if (StandProof.carriesProtected(entity)) {
                return new TwohOverwriteRuntime.Check(Code.SPECIAL, 0);
            }
            long price = (entity instanceof ItemEntity ? formula.eraseItemStack(multiplier)
                    : formula.eraseEntity(multiplier)).souls();
            return new TwohOverwriteRuntime.Check(Code.OK, price);
        }

        var level = actor.serverLevel();
        var pos = target.position();
        var block = target.state();
        if (pos == null || block == null || block.isAir()) {
            return new TwohOverwriteRuntime.Check(Code.TARGET_LOST, 0);
        }
        if (StandProof.protects(block.getBlock().asItem().getDefaultInstance()) || protectedContents(actor, target)) {
            return new TwohOverwriteRuntime.Check(Code.SPECIAL, 0);
        }
        float hardness = block.getDestroySpeed(level, pos);
        if (hardness < 0 || block.is(IMMUNE) || !actor.mayBuild()
                || !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(actor, pos)
                || !JojoModUtil.breakingBlocksEnabled(level, actor)) {
            return new TwohOverwriteRuntime.Check(Code.NO_PERMISSION, 0);
        }
        return new TwohOverwriteRuntime.Check(Code.OK, formula.eraseBlock(hardness, 1, false, multiplier).souls());
    }

    static boolean permitted(ServerPlayer actor, Resolution target) {
        return target.entity() != null || target.position() != null && target.state() != null
                && EraseProbe.allows(actor.serverLevel(), target.position(), target.state(), actor);
    }

    static boolean apply(ServerPlayer actor, Resolution target) {
        var entity = target.entity();
        if (entity != null) {
            if (!entity.isAlive() || entity.getType().is(IMMUNE_ENTITIES) || StandProof.carriesProtected(entity)
                    || entity.getSelfAndPassengers().anyMatch(Player.class::isInstance)) {
                return false;
            }
            entity.discard();
            return entity.isRemoved();
        }
        var level = actor.serverLevel();
        var pos = target.position();
        var before = target.state();
        return pos != null && before != null && permitted(actor, target)
                && level.getBlockState(pos) == before && !protectedContents(actor, target)
                && !StandProof.protects(before.getBlock().asItem().getDefaultInstance())
                && SilentBlocks.set(level, pos, Blocks.AIR.defaultBlockState());
    }

    private static boolean protectedContents(ServerPlayer actor, Resolution target) {
        var pos = target.position();
        var level = actor.serverLevel();
        var blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null) {
            return false;
        }
        if (blockEntity instanceof Container inventory) {
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                if (StandProof.protects(inventory.getItem(slot))) {
                    return true;
                }
            }
        }
        if (containsProtected(level.getCapability(Capabilities.ItemHandler.BLOCK, pos, target.state(), blockEntity, null))) {
            return true;
        }
        for (Direction side : Direction.values()) {
            if (containsProtected(level.getCapability(Capabilities.ItemHandler.BLOCK, pos, target.state(), blockEntity, side))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsProtected(@Nullable IItemHandler items) {
        if (items == null) {
            return false;
        }
        for (int slot = 0; slot < items.getSlots(); slot++) {
            if (StandProof.protects(items.getStackInSlot(slot))) {
                return true;
            }
        }
        return false;
    }
}
