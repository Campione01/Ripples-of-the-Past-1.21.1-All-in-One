package rotp.addons.twoh;

import java.util.Optional;

import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteCost;
import rotp.addons.twoh.overwrite.OverwriteDefinitions;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.block.BlockOverwrites;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.slots.Cells;
import rotp.addons.twoh.overwrite.undo.Contents;
import rotp.addons.twoh.overwrite.undo.WriteRun;
import rotp.core.api.entity.EntityStateRestore;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.util.functions.JojoModUtil;

/** Single-target object writes share the same silent block rules as the black hole. */
final class ObjectErasure {
    private static final TagKey<Block> IMMUNE = TagKey.create(Registries.BLOCK, TheWorldOverHeavenAddon.id("overwrite/immune"));
    private static final TagKey<EntityType<?>> IMMUNE_ENTITIES =
            TagKey.create(Registries.ENTITY_TYPE, TheWorldOverHeavenAddon.id("overwrite/immune"));

    private ObjectErasure() {}

    /** The being that this block or thing is. */
    static Optional<RecordView> being(ServerLevel level, Resolution target) {
        return target.entity() != null ? ConversionService.being(level, target.entity())
                : target.position() != null ? ConversionService.being(level, target.position()) : Optional.empty();
    }

    /** A being in another form is not erased as a thing: it is restored first and then erased by its own rules, at its own price. */
    static TwohOverwriteRuntime.Check eraseQuote(ServerPlayer actor, Resolution target) {
        return target.code() == Code.OK && being(actor.serverLevel(), target).isPresent()
                ? new TwohOverwriteRuntime.Check(Code.BEING_INSIDE, 0) : quote(actor, target);
    }

    /** What an erasure costs, and what stands against it. */
    static TwohOverwriteRuntime.Check quote(ServerPlayer actor, Resolution target) {
        var code = gate(actor, target);
        var entity = target.entity();
        if (code == Code.OK && entity != null && entity.getSelfAndPassengers().anyMatch(Player.class::isInstance)) {
            code = Code.NO_PERMISSION;
        }
        if (code != Code.OK) {
            return new TwohOverwriteRuntime.Check(code, 0);
        }
        var formula = new OverwriteCost(OverwriteDefinitions.current().tuning());
        double multiplier = TwohConfig.value(TwohConfig.SOUL_COST_MULTIPLIER);
        var price = entity instanceof ItemEntity ? formula.eraseItemStack(multiplier) : entity != null ? formula.eraseEntity(multiplier)
                : formula.eraseBlock(target.state().getDestroySpeed(actor.serverLevel(), target.position()), 1, false, multiplier);
        return new TwohOverwriteRuntime.Check(Code.OK, price.souls());
    }

    /** Whether this block or thing can be written on at all; a being that is one can. */
    static Code gate(ServerPlayer actor, Resolution target) {
        if (target.code() != Code.OK) {
            return target.code();
        }
        var entity = target.entity();
        if (entity != null) {
            // a Stand has rules of its own, and its user is who is written on
            return entity.getType().is(IMMUNE_ENTITIES) ? Code.IMMUNE : entity instanceof StandEntity ? Code.WRONG_TARGET
                    : protectedContents(actor, entity) ? Code.SPECIAL : Code.OK;
        }
        var level = actor.serverLevel();
        var pos = target.position();
        var block = target.state();
        if (pos == null || block == null || block.isAir()) {
            return Code.TARGET_LOST;
        }
        if (StandProof.protects(block.getBlock().asItem().getDefaultInstance()) || protectedContents(actor, target)) {
            return Code.SPECIAL;
        }
        return block.getDestroySpeed(level, pos) < 0 || block.is(IMMUNE) || !actor.mayBuild()
                || !level.getWorldBorder().isWithinBounds(pos) || !level.mayInteract(actor, pos)
                || !JojoModUtil.breakingBlocksEnabled(level, actor) ? Code.NO_PERMISSION : Code.OK;
    }

    /** Whether the thing he aimed at is still in his world. */
    static boolean isThere(ServerLevel level, Entity thing) {
        return thing.isAlive() && thing.level() == level && level.getEntity(thing.getUUID()) == thing
                && !(thing instanceof ItemEntity drop && drop.getItem().isEmpty());
    }

    static boolean permitted(ServerPlayer actor, Resolution target) {
        return target.entity() != null || target.position() != null && target.state() != null
                && EraseProbe.allows(actor.serverLevel(), target.position(), target.state(), actor);
    }

    static boolean apply(ServerPlayer actor, Resolution target, WriteRun run) {
        var entity = target.entity();
        if (entity != null) {
            if (!entity.isAlive() || entity.getType().is(IMMUNE_ENTITIES) || protectedContents(actor, entity)
                    || entity.getSelfAndPassengers().anyMatch(Player.class::isInstance)) {
                return false;
            }
            return run.take(entity);
        }
        var level = actor.serverLevel();
        var pos = target.position();
        var before = target.state();
        if (pos == null || before == null || !permitted(actor, target)
                || level.getBlockState(pos) != before || protectedContents(actor, target)
                || StandProof.protects(before.getBlock().asItem().getDefaultInstance())
                || !StandBlockBreaking.canBreak(level, pos, actor)) {
            return false;
        }
        // A paid hit can succeed with a crack. Only the finishing hit writes the block.
        return !StandBlockBreaking.hit(level, pos, actor) || run.erase(pos);
    }

    /** How many items go with a block or a thing that is erased or reshaped, as {@link Contents#count} tells it. */
    static int contents(ServerLevel level, Resolution target) {
        // Whatever others put into a being lies down before it becomes another thing.
        if (being(level, target).isPresent()) return 0;
        var entity = target.entity();
        if (entity != null) {
            // A drop or a projectile holds nothing: it is the item.
            return entity instanceof ItemEntity || entity instanceof Projectile || entity instanceof ItemSupplier ? 0
                    : Contents.count(EntityStateRestore.capture(entity).tag());
        }
        var pos = target.position();
        var chunk = pos == null ? null : level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? 0 : Contents.count(chunk.getBlockEntityNbtForSaving(pos, level.registryAccess()));
    }

    static boolean protectedContents(ServerPlayer actor, Entity entity) {
        return StandProof.carriesProtected(entity) || entity instanceof ItemEntity drop && isProtected(actor, drop.getItem())
                        && ConversionService.being(actor.serverLevel(), drop).isEmpty()
                // What a mob carries goes with the mob.
                || !(entity instanceof Mob) && Cells.of(entity).cells().stream().anyMatch(cell -> isProtected(actor, cell.stack()));
    }

    private static boolean protectedContents(ServerPlayer actor, Resolution target) {
        var pos = target.position();
        var level = actor.serverLevel();
        var blockEntity = level.getBlockEntity(pos);
        if (blockEntity == null) {
            return false;
        }
        if (blockEntity instanceof Container inventory && containsProtected(actor, inventory)) {
            return true;
        }
        if (containsProtected(actor, BlockOverwrites.itemHandler(level, pos, target.state(), blockEntity, null))) {
            return true;
        }
        for (Direction side : Direction.values()) {
            if (containsProtected(actor, BlockOverwrites.itemHandler(level, pos, target.state(), blockEntity, side))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsProtected(ServerPlayer actor, Container inventory) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (isProtected(actor, inventory.getItem(slot))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsProtected(ServerPlayer actor, @Nullable IItemHandler items) {
        if (items == null) {
            return false;
        }
        for (int slot = 0; slot < items.getSlots(); slot++) {
            if (isProtected(actor, items.getStackInSlot(slot))) {
                return true;
            }
        }
        return false;
    }

    /** Also an item with a being in it: that has a record of its own, and an undo here would bring it a second time. */
    private static boolean isProtected(ServerPlayer actor, ItemStack stack) {
        return StandProof.protects(stack) || ConversionService.holds(actor.server, stack);
    }
}
