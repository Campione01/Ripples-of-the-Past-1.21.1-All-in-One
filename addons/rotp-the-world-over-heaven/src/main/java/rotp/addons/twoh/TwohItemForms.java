package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.ItemCreation.Refusal;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.FormTarget;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.core.api.history.SilentBlocks;

/** Single-source FORM operations with an item result. The caller owns charging and accounting. */
final class TwohItemForms {
    private static final ResourceLocation FORM = TheWorldOverHeavenAddon.id("form");

    private TwohItemForms() {}

    record Preparation(Code code, @Nullable Refusal itemRefusal, @Nullable Plan plan) {}
    record Commit(Code code, @Nullable Refusal itemRefusal, @Nullable ItemEntity output) {}

    static Preparation prepare(ServerPlayer actor, Resolution target, Item output) {
        Code code = sourceStatus(actor, target);
        if (code != Code.OK) {
            return new Preparation(code, null, null);
        }
        ItemEntity sourceItem = target.entity() instanceof ItemEntity item ? item : null;
        int count = sourceItem == null ? 1
                : Math.min(sourceItem.getItem().getCount(), output.getDefaultInstance().getMaxStackSize());
        Refusal refusal = changeRefusal(actor, output, count);
        if (refusal != null) {
            return new Preparation(refusalCode(refusal), refusal, null);
        }
        return new Preparation(Code.OK, null, new Plan(actor, target, sourceItem, output, count, false));
    }

    static Preparation prepareCreation(ServerPlayer actor, Resolution target, Item output, int requested) {
        Code code = creationSourceStatus(actor, target);
        if (code != Code.OK) {
            return new Preparation(code, null, null);
        }
        int count = creationCount(actor, output, requested);
        Refusal refusal = creationRefusal(actor, output, count);
        if (refusal != null) {
            return new Preparation(refusalCode(refusal), refusal, null);
        }
        return new Preparation(Code.OK, null, new Plan(actor, target, null, output, count, true));
    }

    private static int creationCount(ServerPlayer actor, Item item, int requested) {
        int stackCount = Math.max(0, Math.min(requested, item.getDefaultInstance().getMaxStackSize()));
        var params = TwohCorpseLimits.formParams(FormTarget.EMPTY, FormTarget.ITEM, false, 0.0, stackCount);
        var decision = TwohCorpseLimits.check(actor, FORM, params);
        return decision.status() == TwohCorpseLimits.Status.DENY ? 0 : decision.params().targetCount();
    }

    private static @Nullable Refusal creationRefusal(ServerPlayer actor, Item item, int count) {
        Refusal refusal = ItemCreation.releaseRefusal(actor, item, count);
        if (refusal != null) {
            return refusal;
        }
        return rarityRefusal(actor, item, TwohCorpseLimits.limitsFor(actor, FORM));
    }

    static @Nullable Refusal changeRefusal(ServerPlayer actor, Item item, int count) {
        Refusal refusal = ItemCreation.releaseRefusal(actor, item, count);
        if (refusal != null) return refusal;
        var limits = TwohCorpseLimits.limitsFor(actor, FORM);
        return ownMaterialsOnly(limits) ? rarityRefusal(actor, item, limits) : null;
    }

    static boolean ownMaterialsOnly(ServerPlayer actor) {
        return ownMaterialsOnly(TwohCorpseLimits.limitsFor(actor, FORM));
    }

    private static boolean ownMaterialsOnly(Limits limits) {
        return limits.enabled("previously_owned") && limits.number("max_side", 7) < 3;
    }

    private static @Nullable Refusal rarityRefusal(ServerPlayer actor, Item item, Limits limits) {
        boolean eligible = TwohCorpseLimits.formItemEligible(limits, true, true,
                item.getDefaultInstance().getRarity() == Rarity.COMMON, TwohItemScarcity.value(actor.server, item));
        return eligible ? null : Refusal.TOO_RARE;
    }

    static final class Plan {
        private final ResourceKey<Level> dimension;
        private final UUID author;
        private final @Nullable BlockPos block;
        private final @Nullable BlockState state;
        private final @Nullable UUID itemId;
        private final ItemStack original;
        private final Item item;
        private final int count;
        private final boolean creation;
        private boolean attempted;

        private Plan(ServerPlayer actor, Resolution target, @Nullable ItemEntity sourceItem, Item item, int count,
                boolean creation) {
            dimension = actor.serverLevel().dimension();
            author = actor.getUUID();
            block = target.position() != null ? target.position().immutable() : null;
            state = target.state();
            itemId = sourceItem != null ? sourceItem.getUUID() : null;
            original = sourceItem != null ? sourceItem.getItem().copy() : ItemStack.EMPTY;
            this.item = item;
            this.count = count;
            this.creation = creation;
        }

        Item item() {
            return item;
        }

        int count() {
            return count;
        }

        boolean createsItem() {
            return creation;
        }

        /** Commit once, on the server thread, with the caller's freshly revalidated lock resolution. */
        Commit commit(ServerPlayer actor, Resolution target) {
            ServerLevel level = actor.serverLevel();
            if (attempted || !author.equals(actor.getUUID()) || !dimension.equals(level.dimension())) {
                return rejected(Code.TARGET_LOST);
            }
            attempted = true;
            Commit refusal = check(actor, target);
            if (refusal != null) {
                return refusal;
            }
            if (block != null && !creation) {
                if (!EraseProbe.allows(level, block, state, actor)) {
                    return rejected(Code.NO_PERMISSION);
                }
                refusal = check(actor, target);
                if (refusal != null) {
                    return refusal;
                }
            }

            ItemEntity sourceItem = target.entity() instanceof ItemEntity source ? source : null;
            Vec3 origin = sourceItem != null ? sourceItem.position() : Vec3.atCenterOf(block);
            var stack = new ItemStack(item, count);
            var drop = new ItemEntity(level, origin.x, origin.y, origin.z, stack.copy());
            // The join event may veto or change the source. Keep the new item inert until the source is consumed.
            drop.setNeverPickUp();
            drop.setDeltaMovement(Vec3.ZERO);
            boolean committed = false;
            try {
                if (!level.addFreshEntity(drop) || !drop.isAlive() || !ItemStack.matches(stack, drop.getItem())
                        || !origin.equals(drop.position())) {
                    return rejected(Code.PROTECTED);
                }
                refusal = check(actor, target);
                if (refusal != null) {
                    return refusal;
                }
                if (sourceItem != null) {
                    if (!origin.equals(sourceItem.position())) {
                        return rejected(Code.TARGET_LOST);
                    }
                    // A fresh entity does not inherit the source's revive/death-drop or other persistent metadata.
                    sourceItem.discard();
                    if (!sourceItem.isRemoved()) {
                        return rejected(Code.PROTECTED);
                    }
                }
                else if (!creation && !SilentBlocks.set(level, block, Blocks.AIR.defaultBlockState())) {
                    return rejected(Code.TARGET_LOST);
                }
                committed = true;
                drop.setDefaultPickUpDelay();
                return new Commit(Code.OK, null, drop);
            } finally {
                if (!committed) {
                    drop.discard();
                }
            }
        }

        private @Nullable Commit check(ServerPlayer actor, Resolution target) {
            if (!dimension.equals(actor.serverLevel().dimension())) {
                return rejected(Code.TARGET_LOST);
            }
            Code code = creation ? creationSourceStatus(actor, target) : sourceStatus(actor, target);
            if (code != Code.OK) {
                return rejected(code);
            }
            boolean sameSource = itemId != null
                    ? target.entity() instanceof ItemEntity source && itemId.equals(source.getUUID())
                        && ItemStack.matches(original, source.getItem())
                    : target.entity() == null && block.equals(target.position()) && state == target.state();
            if (!sameSource) {
                return rejected(Code.TARGET_LOST);
            }
            Refusal refusal = creation ? creationRefusal(actor, item, count) : changeRefusal(actor, item, count);
            if (creation && refusal == null && creationCount(actor, item, count) != count) {
                refusal = Refusal.INVALID_COUNT;
            }
            return refusal == null ? null : new Commit(refusalCode(refusal), refusal, null);
        }
    }

    private static Code creationSourceStatus(ServerPlayer actor, Resolution target) {
        if (target.code() != Code.OK) {
            return target.code();
        }
        ServerLevel level = actor.serverLevel();
        var pos = target.position();
        var state = target.state();
        if (pos == null || state == null || !state.isAir() || level.isOutsideBuildHeight(pos)) {
            return Code.TARGET_LOST;
        }
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || chunk.getBlockState(pos) != state) {
            return Code.TARGET_LOST;
        }
        return actor.mayBuild() && level.mayInteract(actor, pos) ? Code.OK : Code.NO_PERMISSION;
    }

    private static Code sourceStatus(ServerPlayer actor, Resolution target) {
        if (target.code() != Code.OK) {
            return target.code();
        }
        ServerLevel level = actor.serverLevel();
        if (target.entity() != null) {
            if (!(target.entity() instanceof ItemEntity source)) {
                return Code.WRONG_TARGET;
            }
            if (!source.isAlive() || source.level() != level
                    || level.getEntity(source.getUUID()) != source || source.getItem().isEmpty()) {
                return Code.TARGET_LOST;
            }
        }
        else {
            var pos = target.position();
            var state = target.state();
            if (pos == null || state == null || state.isAir() || level.isOutsideBuildHeight(pos)) {
                return Code.TARGET_LOST;
            }
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null || chunk.getBlockState(pos) != state) {
                return Code.TARGET_LOST;
            }
        }
        // Reuse the single-object source gate, including block items, inventories, and sided capabilities.
        return ObjectErasure.quote(actor, target).code();
    }

    private static Code refusalCode(Refusal refusal) {
        return switch (refusal) {
            case SPECIAL -> Code.SPECIAL;
            case FORM_FORBIDDEN -> Code.FORM_FORBIDDEN;
            case NOT_OWNED, TOO_RARE, INVALID_COUNT -> Code.PROTECTED;
        };
    }

    private static Commit rejected(Code code) {
        return new Commit(code, null, null);
    }
}
