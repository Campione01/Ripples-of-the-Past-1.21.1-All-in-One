package rotp.addons.bnrwk;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import rotp.addons.bnrwk.entity.ClockBombEntity;
import rotp.core.api.overwrite.ApplyContext;
import rotp.core.api.overwrite.OperationSchema;
import rotp.core.api.overwrite.OverwriteProvider;
import rotp.core.api.overwrite.PriceTerms;
import rotp.core.api.overwrite.Receipt;
import rotp.core.api.overwrite.Refusal;
import rotp.core.api.overwrite.RestoreContext;
import rotp.core.api.overwrite.RestoreOutcome;
import rotp.core.api.overwrite.SubjectRef;
import rotp.core.api.overwrite.WritePlan;
import rotp.core.api.overwrite.WriteRequest;

import static rotp.core.api.overwrite.SubjectRef.Kind.HELD_ITEM;
import static rotp.core.api.overwrite.SubjectRef.Kind.ITEM_ENTITY;
import static rotp.core.api.overwrite.SubjectRef.Kind.MOB;
import static rotp.core.api.overwrite.SubjectRef.Kind.PLAYER;
import static rotp.core.api.overwrite.SubjectRef.Kind.SELF;

/** One clock, whether it is a stored pin or its world entity. Never snapshot the item itself. */
final class PinOverwrite implements OverwriteProvider {
    static final ResourceLocation HANDLER = BnrwkAddon.id("pin_pause");
    static final ResourceLocation HELD = BnrwkAddon.id("sbr/held_pin_pause");
    static final ResourceLocation CLOCK = BnrwkAddon.id("sbr/clock_pin_pause");
    private static final int DURATION = 100;
    private static final OperationSchema PLAYER_PIN = schema(HELD, Set.of(SELF, PLAYER, HELD_ITEM));
    private static final OperationSchema ITEM_PIN = schema(CLOCK, Set.of(MOB, ITEM_ENTITY));

    private static OperationSchema schema(ResourceLocation id, Set<SubjectRef.Kind> targets) {
        var mode = new OperationSchema.Mode(targets, OperationSchema.Intent.BENEFICIAL,
                OperationSchema.SelfAccess.DIRECT, Optional.empty(), Set.of(), Map.of());
        return new OperationSchema(id, 1, OperationSchema.Kind.STATE, Map.of("", mode));
    }

    @Override
    public List<OperationSchema> schema() {
        return List.of(PLAYER_PIN, ITEM_PIN);
    }

    /** A borrowed view of a single native pin. Only its identity goes in the receipt. */
    private record Pin(Entity holder, String slot, @Nullable ItemStack stack, @Nullable ListTag pins,
            CompoundTag tag) {
        long uid() { return tag.getLong("Uid"); }
        PinPause pause() { return PinPause.read(tag); }

        int remaining(long now) {
            if (holder instanceof ClockBombEntity bomb) return bomb.getFuseLeft();
            return tag.contains(BombUtil.HELD_FUSE_TAG) ? tag.getInt(BombUtil.HELD_FUSE_TAG)
                    : (int) (tag.getLong("Detonate") - now);
        }

        CompoundTag identity() {
            CompoundTag id = new CompoundTag();
            id.putUUID("Holder", holder.getUUID());
            id.putString("Slot", slot);
            id.putLong("Uid", uid());
            if (tag.hasUUID("Owner")) id.putUUID("Owner", tag.getUUID("Owner"));
            if (stack != null) id.putString("Item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            return id;
        }

        void update(@Nullable PinPause value, long now) {
            if (holder instanceof ClockBombEntity bomb) {
                bomb.setPause(value);
                return;
            }
            if (value == null) {
                pause().resume(tag, now);
            } else {
                value.save(tag);
                value.track(holder, slot);
            }
            if (holder instanceof ItemEntity drop) {
                ItemStack copy = stack.copy();
                ArmedItems.setPins(copy, pins);
                drop.setItem(copy);
            } else {
                ArmedItems.setPins(stack, pins);
                if (holder instanceof Player player) {
                    player.getInventory().setChanged();
                    player.containerMenu.broadcastChanges();
                }
            }
        }
    }

    @Nullable
    private static Pin stored(Entity holder, String slot, ItemStack stack, @Nullable Long uid) {
        if (stack.isEmpty() || BombUtil.isProtected(stack)) return null;
        ListTag pins = ArmedItems.getPins(stack);
        if (pins == null) return null;
        for (int i = 0; i < pins.size(); i++) {
            CompoundTag tag = pins.getCompound(i);
            if (!tag.contains("Uid")) continue;
            if (uid == null ? PinPause.read(tag) == null : tag.getLong("Uid") == uid) {
                return new Pin(holder, slot, stack, pins, tag);
            }
        }
        return null;
    }

    private static Pin live(ClockBombEntity bomb) {
        return new Pin(bomb, "live", null, null, bomb.writeStored());
    }

    @Nullable
    private static Pin attached(ServerLevel level, Entity carrier) {
        return level.getEntitiesOfClass(ClockBombEntity.class, carrier.getBoundingBox().inflate(1.5),
                p -> !p.isSmall() && p.isAttachedTo(carrier) && p.pause() == null && p.getFuseLeft() > 0)
                .stream().min(Comparator.comparingLong(ClockBombEntity::pinUid)).map(PinOverwrite::live).orElse(null);
    }

    @Nullable
    private static Entity subject(WriteRequest req) {
        UUID id = req.target() instanceof SubjectRef.Item item ? item.holder()
                : ((SubjectRef.Entity) req.target()).entityId();
        return req.writer().getUUID().equals(id) ? req.writer() : req.level().getEntity(id);
    }

    @Nullable
    private static Pin select(WriteRequest req) {
        Entity entity = subject(req);
        if (entity == null || !entity.isAlive()) return null;
        SubjectRef.Item item = req.target() instanceof SubjectRef.Item it ? it : null;
        if (req.operationId().equals(HELD)) {
            if (!(entity instanceof Player player)) return null;
            if (player == req.writer()) {
                if (req.target().kind() == PLAYER) return null;
                for (var hand : InteractionHand.values()) {
                    Pin pin = hand(player, hand, item);
                    if (pin != null) return pin;
                }
                return item == null ? attached(req.level(), player) : null;
            }
            if (req.target().kind() == SELF || req.route() != WriteRequest.Route.CONTACT
                    || req.evidence().contact().isEmpty()) return null;
            Vec3 start = req.writer().getEyePosition();
            Vec3 delta = req.evidence().contact().get().subtract(start);
            // The server supplies the actual contact, not a hand selected on the page.
            BombUtil.Touch hit = BombUtil.touchEntity(req.level(), req.writer(), start, delta.normalize(),
                    delta.length() + 0.001);
            if (hit == null || hit.entity() != player || hit.hand() == null) return null;
            return hand(player, hit.hand(), item);
        }
        if (req.target().kind() == ITEM_ENTITY && entity instanceof ItemEntity drop) {
            ItemStack stack = drop.getItem();
            if (BombUtil.isProtected(stack) || !matches(item, stack)) return null;
            Pin pin = stored(drop, "drop", stack, null);
            return pin != null ? pin : attached(req.level(), drop);
        }
        if (req.target().kind() == MOB && entity instanceof Mob mob) {
            for (var slot : EquipmentSlot.values()) {
                Pin pin = stored(mob, slot.getName(), mob.getItemBySlot(slot), null);
                if (pin != null) return pin;
            }
        }
        return null;
    }

    private static boolean matches(@Nullable SubjectRef.Item item, ItemStack stack) {
        return item == null || BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(item.itemId());
    }

    @Nullable
    private static Pin hand(Player player, InteractionHand hand, @Nullable SubjectRef.Item item) {
        String slot = hand == InteractionHand.MAIN_HAND ? "mainhand" : "offhand";
        if (item != null && !item.location().equals(slot)) return null;
        ItemStack stack = player.getItemInHand(hand);
        return matches(item, stack) ? stored(player, slot, stack, null) : null;
    }

    /**
     * A writer who asks for himself may have the pin in his body or on a thing in his hand, and the host has to tell them
     * apart. The place is this provider's own: what may be paused there is judged by {@link BombUtil#isProtected} alone.
     */
    private static SubjectRef sitsOn(SubjectRef target, Pin pin) {
        return target.kind() != SELF || pin.stack() == null ? target
                : new SubjectRef.Item(HELD_ITEM, target.dimension(), pin.holder().getUUID(), "pin/" + pin.slot(),
                        BuiltInRegistries.ITEM.getKey(pin.stack().getItem()), Optional.empty());
    }

    @Override
    public WritePlan plan(WriteRequest req) {
        OperationSchema schema = HELD.equals(req.operationId()) ? PLAYER_PIN : ITEM_PIN;
        if (!HANDLER.equals(req.handlerId()) || !schema.operationId().equals(req.operationId())
                || !schema.accepts(req.target().kind(), req.parameters())
                || req.writer().serverLevel() != req.level()
                || !req.target().dimension().equals(req.level().dimension().location())) {
            return new Refusal(Refusal.Code.WRONG_TARGET);
        }
        long duration = Math.min(DURATION, (long) req.tier().number("duration_ticks", DURATION));
        if (!req.tier().allows("")) return new Refusal(Refusal.Code.TIER_REQUIRED);
        if (duration <= 0 || req.tier().number("max_targets", 1) < 1) return new Refusal(Refusal.Code.LIMIT_REACHED);
        if (req.target().kind() == PLAYER && (req.route() != WriteRequest.Route.CONTACT
                || req.evidence().contact().isEmpty())) return new Refusal(Refusal.Code.NO_PERMISSION);
        Pin pin = select(req);
        if (pin == null || pin.remaining(req.gameTime()) <= 0) return new Refusal(Refusal.Code.TARGET_LOST);
        String generation = Long.toUnsignedString(pin.uid());
        var member = new WritePlan.Participant(sitsOn(req.target(), pin), BnrwkAddon.id("pin/" + generation), generation,
                OptionalLong.empty());
        CompoundTag identity = pin.identity();
        identity.putUUID("Writer", req.writer().getUUID());
        identity.putString("Operation", req.operationId().toString());
        return new WritePlan.Ready(req.parameters(), duration,
                new PriceTerms("", 1, 1, Map.of(), OperationSchema.Intent.BENEFICIAL),
                List.of(member), Optional.empty(), Optional.empty(), identity);
    }

    @Override
    public ApplyResult apply(ApplyContext context, WritePlan.Ready ready) {
        WriteRequest req = context.request();
        if (!(plan(req) instanceof WritePlan.Ready fresh) || !fresh.nativePlan().equals(ready.nativePlan())
                || !fresh.participants().equals(ready.participants()) || !fresh.effective().equals(ready.effective())
                || ready.durationTicks() > fresh.durationTicks()) return new Refusal(Refusal.Code.CONFLICT);
        long until = context.expiresAt().orElse(context.gameTime() + ready.durationTicks());
        if (until <= context.gameTime() || until - context.gameTime() > ready.durationTicks()) {
            return new Refusal(Refusal.Code.LIMIT_REACHED);
        }
        Pin pin = select(req);
        int left = pin.remaining(context.gameTime());
        if (left <= 0) return new Refusal(Refusal.Code.TARGET_LOST);
        var pause = new PinPause(context.recordId(), until, left);
        CompoundTag receipt = ready.nativePlan();
        pause.save(receipt);
        pin.update(pause, context.gameTime());
        return new Receipt(1, receipt);
    }

    @Nullable
    private static Pin locate(MinecraftServer server, UUID holder, String slot, long uid) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(holder);
            if (entity instanceof ClockBombEntity bomb && bomb.pinUid() == uid) return live(bomb);
            if (entity instanceof ItemEntity drop) return stored(drop, "drop", drop.getItem(), uid);
            if (entity instanceof LivingEntity living) {
                if (slot.startsWith("slot/") && living instanceof Player player) {
                    int index = Integer.parseInt(slot.substring(5));
                    return stored(player, slot, player.getInventory().getItem(index), uid);
                }
                EquipmentSlot equipment = EquipmentSlot.CODEC.byName(slot);
                if (equipment != null) return stored(living, slot, living.getItemBySlot(equipment), uid);
            }
        }
        return null;
    }

    @Override
    public RestoreOutcome restore(RestoreContext context, Receipt receipt) {
        return resolve(context, receipt, true);
    }

    @Override
    public RestoreOutcome reconcile(RestoreContext context, Receipt receipt) {
        return resolve(context, receipt, false);
    }

    private RestoreOutcome resolve(RestoreContext ctx, Receipt receipt, boolean undo) {
        if (receipt.version() != 1) return RestoreOutcome.UNAVAILABLE;
        CompoundTag data = receipt.data();
        PinPause issued = PinPause.read(data);
        if (issued == null || !issued.record().equals(ctx.recordId()) || !ctx.handlerId().equals(HANDLER)
                || !ctx.operationId().toString().equals(data.getString("Operation"))
                || !data.hasUUID("Writer") || !ctx.authorId().equals(data.getUUID("Writer"))
                || !data.hasUUID("Holder") || !data.contains("Uid") || ctx.participants().size() != 1
                || !ctx.participants().getFirst().generation().equals(Long.toUnsignedString(data.getLong("Uid")))) {
            return RestoreOutcome.CONFLICT;
        }
        var current = PinPause.locate(ctx.server(), ctx.recordId());
        if (current != null && current.slot().equals("spent")) return RestoreOutcome.FINISHED;
        UUID holder = current == null ? data.getUUID("Holder") : current.holder();
        String slot = current == null ? data.getString("Slot") : current.slot();
        Pin pin = locate(ctx.server(), holder, slot, data.getLong("Uid"));
        if (pin == null) return ctx.gameTime() >= issued.until() ? RestoreOutcome.FINISHED : RestoreOutcome.UNAVAILABLE;
        if (pin.pause() == null) return RestoreOutcome.FINISHED;
        if (!pin.pause().record().equals(ctx.recordId())) return RestoreOutcome.SUPERSEDED;
        if (!issued.equals(pin.pause()) || !java.util.Objects.equals(pin.tag().get("Owner"), data.get("Owner"))) {
            return RestoreOutcome.CONFLICT;
        }
        if (!undo && ctx.gameTime() < issued.until()) {
            issued.track(pin.holder(), pin.slot());
            return RestoreOutcome.ACTIVE;
        }
        pin.update(null, ctx.gameTime());
        PinPause.forget(ctx.server(), ctx.recordId());
        return RestoreOutcome.RESTORED;
    }
}
