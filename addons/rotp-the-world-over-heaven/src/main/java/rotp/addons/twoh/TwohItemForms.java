package rotp.addons.twoh;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.ItemCreation.Refusal;
import rotp.addons.twoh.api.EraseProbe;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.OverwriteTargetLock.Resolution;
import rotp.addons.twoh.overwrite.conversion.ConversionResult;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.conversion.ConversionService.RecordView;
import rotp.addons.twoh.overwrite.conversion.FormAnswers;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.FormTarget;
import rotp.addons.twoh.overwrite.limits.TwohCorpseLimits.Limits;
import rotp.addons.twoh.overwrite.undo.WriteRun;

/** Single-source FORM operations with an item result. The caller owns charging and accounting. */
final class TwohItemForms {
    private static final ResourceLocation FORM = TheWorldOverHeavenAddon.id("form");
    /** How far off its wall what hung there drops, in blocks; as when the game drops it. */
    private static final double OFF_THE_WALL_BLOCKS = 0.15;

    private TwohItemForms() {}

    record Preparation(Code code, @Nullable Refusal itemRefusal, @Nullable Plan plan) {}
    record Commit(Code code, @Nullable Refusal itemRefusal, @Nullable ItemEntity output) {}

    static Preparation prepare(ServerPlayer actor, Resolution target, Item output) {
        Code code = sourceStatus(actor, target);
        if (code != Code.OK) {
            return new Preparation(code, null, null);
        }
        int count = target.entity() instanceof ItemEntity drop
                ? Math.min(drop.getItem().getCount(), output.getDefaultInstance().getMaxStackSize()) : 1;
        Refusal refusal = changeRefusal(actor, output, count);
        if (refusal != null) {
            return new Preparation(refusalCode(refusal), refusal, null);
        }
        var being = ObjectErasure.being(actor.serverLevel(), target).map(RecordView::id).orElse(null);
        if (being != null) {
            code = TwohLivingForms.code(ConversionService.reshapeRefusal(actor, being, form(output), origin(target)));
            if (code != Code.OK) {
                return new Preparation(code, null, null);
            }
        }
        return new Preparation(Code.OK, null, new Plan(actor, target, output, count, false, being));
    }

    private static ConversionResult form(Item item) {
        return new ConversionResult(ConversionResult.Kind.ITEM, BuiltInRegistries.ITEM.getKey(item));
    }

    private static Vec3 origin(Resolution target) {
        var thing = target.entity();
        if (thing == null) return Vec3.atCenterOf(target.position());
        return thing instanceof HangingEntity hung ? hung.position().relative(hung.getDirection(), OFF_THE_WALL_BLOCKS) : thing.position();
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
        return new Preparation(Code.OK, null, new Plan(actor, target, output, count, true, null));
    }

    /** How many of these his parts of the Corpse let him make at once, at most {@code requested}. */
    static int creationCount(ServerPlayer actor, Item item, int requested) {
        int stackCount = Math.max(0, Math.min(requested, item.getDefaultInstance().getMaxStackSize()));
        var params = TwohCorpseLimits.formParams(FormTarget.EMPTY, FormTarget.ITEM, false, 0.0, stackCount);
        var decision = TwohCorpseLimits.check(actor, FORM, params);
        return decision.status() == TwohCorpseLimits.Status.DENY ? 0 : decision.params().targetCount();
    }

    static @Nullable Refusal creationRefusal(ServerPlayer actor, Item item, int count) {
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
        /** The thing it is made of; null for a block or for nothing. */
        private final @Nullable UUID thing;
        /** What that is, if it is a drop. */
        private final ItemStack original;
        private final Item item;
        private final int count;
        private final boolean creation;
        /** The newest overwrite of the being that the block or the thing is. */
        private final @Nullable UUID being;
        private boolean attempted;

        private Plan(ServerPlayer actor, Resolution target, Item item, int count, boolean creation, @Nullable UUID being) {
            dimension = actor.serverLevel().dimension();
            author = actor.getUUID();
            block = target.position() != null ? target.position().immutable() : null;
            state = target.state();
            thing = target.entity() != null ? target.entity().getUUID() : null;
            original = target.entity() instanceof ItemEntity drop ? drop.getItem().copy() : ItemStack.EMPTY;
            this.item = item;
            this.count = count;
            this.creation = creation;
            this.being = being;
        }

        Item item() {
            return item;
        }

        int count() {
            return count;
        }

        /** Commit once, on the server thread, with the caller's freshly revalidated lock resolution. */
        Commit commit(ServerPlayer actor, Resolution target, WriteRun run) {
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

            Vec3 origin = origin(target);
            if (being != null) {
                var outcome = ConversionService.reshape(actor, being, form(item), FormAnswers.NONE.withSeconds(run.seconds()), origin,
                        run.realm());
                return new Commit(TwohLivingForms.code(outcome.code()), null, (ItemEntity) outcome.representation());
            }
            var source = target.entity();
            var stood = source == null ? null : source.position();
            var stack = run.timed(item.getDefaultInstance().copyWithCount(count));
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
                if (source != null) {
                    if (!source.position().equals(stood)) {
                        return rejected(Code.TARGET_LOST);
                    }
                    // A fresh entity does not inherit the source's revive/death-drop or other persistent metadata.
                    if (!run.take(source)) {
                        return rejected(Code.PROTECTED);
                    }
                }
                else if (!creation && !run.erase(block)) {
                    return rejected(Code.TARGET_LOST);
                }
                run.made(drop);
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
            var source = target.entity();
            boolean sameSource = thing == null ? source == null && block.equals(target.position()) && state == target.state()
                    : source != null && thing.equals(source.getUUID())
                        && ItemStack.matches(original, source instanceof ItemEntity drop ? drop.getItem() : ItemStack.EMPTY);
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
            if (!ObjectErasure.isThere(level, target.entity())) {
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
        return ObjectErasure.gate(actor, target);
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
