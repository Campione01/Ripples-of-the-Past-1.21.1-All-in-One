package rotp.addons.twoh.item;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import rotp.addons.twoh.DiaryPaths;
import rotp.addons.twoh.HeavenPlace;
import rotp.addons.twoh.HeavenPlace.Missing;
import rotp.addons.twoh.OptionalText;
import rotp.addons.twoh.TwohAscension;
import rotp.addons.twoh.TwohAscensionRequirements;
import rotp.addons.twoh.TwohAscensionRite;
import rotp.addons.twoh.TwohItems;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.net.TwohClientHooks;
import rotp.core.api.sinner.SinnerQuotas;
import rotp.core.api.sinner.SinnerSoulLedger;
import rotp.core.api.world.DimensionNames;

import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

public final class DioDiaryItem extends Item {
    public static final int ASCENSION_TICKS = TwohAscensionRequirements.DEFAULT_HOLD_TICKS;

    public DioDiaryItem(Properties properties) {
        super(properties);
    }

    public record DiaryOwner(UUID id, String name) {
        public static final Codec<DiaryOwner> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(DiaryOwner::id),
                Codec.STRING.fieldOf("name").forGetter(DiaryOwner::name)
        ).apply(instance, DiaryOwner::new));

        public static final StreamCodec<RegistryFriendlyByteBuf, DiaryOwner> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, DiaryOwner::id,
                ByteBufCodecs.STRING_UTF8, DiaryOwner::name,
                DiaryOwner::new);
    }

    public static final class DiaryStar {
        private static final DiaryStar EMPTY = new DiaryStar(ItemStack.EMPTY);
        public static final Codec<DiaryStar> CODEC =
                ItemStack.OPTIONAL_CODEC.xmap(DiaryStar::new, DiaryStar::copyStack);
        public static final StreamCodec<RegistryFriendlyByteBuf, DiaryStar> STREAM_CODEC =
                ItemStack.OPTIONAL_STREAM_CODEC.map(DiaryStar::new, DiaryStar::copyStack);

        private final ItemStack stack;

        public DiaryStar(ItemStack stack) {
            this.stack = stack.is(Items.NETHER_STAR) && stack.getCount() == 1 ? stack.copy() : ItemStack.EMPTY;
        }

        private ItemStack copyStack() {
            return stack.copy();
        }

        private boolean isEmpty() {
            return stack.isEmpty();
        }

        @Override
        public boolean equals(Object object) {
            return this == object || object instanceof DiaryStar other
                    && ItemStack.isSameItemSameComponents(stack, other.stack);
        }

        @Override
        public int hashCode() {
            return ItemStack.hashItemAndComponents(stack);
        }
    }

    /** Returns a copy of the diary's stored star, or an empty stack. */
    public static ItemStack star(ItemStack diary) {
        return storedStar(diary).copyStack();
    }

    public static boolean hasStar(ItemStack diary) {
        return !storedStar(diary).isEmpty();
    }

    private static DiaryStar storedStar(ItemStack diary) {
        return diary.getOrDefault(TwohItems.DIARY_STAR.get(), DiaryStar.EMPTY);
    }

    public static Optional<DiaryOwner> owner(ItemStack diary) {
        return Optional.ofNullable(diary.get(TwohItems.DIARY_OWNER.get()));
    }

    public static Optional<String> ownerName(ItemStack diary) {
        return owner(diary).map(DiaryOwner::name);
    }

    public static boolean canAscend(Player player, ItemStack diary) {
        return TwohConfig.enabled() && HeavenPlace.firstMissing(player, diary) == Missing.NONE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack diary = player.getItemInHand(hand);
        if (level.isClientSide()) {
            // Only the server can admit the hold. The synced use flag starts the client item animation.
            if (!TwohConfig.enabled() || HeavenPlace.firstMissing(player, diary) != Missing.NONE) {
                TwohClientHooks.get().openDiary(player, hand);
            }
            return InteractionResultHolder.consume(diary);
        }
        if (player instanceof ServerPlayer serverPlayer) {
            if (!TwohConfig.enabled()) {
                player.displayClientMessage(Component.translatable("message.rotp_twoh.twoh_disabled"), true);
                return InteractionResultHolder.pass(diary);
            }
            // only The World's line reads the rite here: the client has already shut the book on a reader of neither
            // path (the lock line and line 52) or opened the Whitesnake line's pages, and The World's missing-condition
            // line would cover that (final acceptance G6-D8)
            if (!DiaryPaths.readsRite(serverPlayer)) {
                return InteractionResultHolder.pass(diary);
            }
            Missing missing = TwohAscensionRite.begin(serverPlayer, hand, diary);
            if (missing == Missing.NONE) {
                return InteractionResultHolder.consume(diary);
            }
            player.displayClientMessage(missingMessage(player, missing), true);
        }
        return InteractionResultHolder.pass(diary);
    }

    private static Component missingMessage(Player player, Missing missing) {
        return switch (missing) {
            case STAND -> Component.translatable("message.rotp_twoh.ascension_needs_world");
            case SOULS -> Component.translatable("message.rotp_twoh.ascension_needs_souls");
            case STAR -> Component.translatable("message.rotp_twoh.ascension_needs_star");
            case FRIEND -> Component.translatable("message.rotp_twoh.ascension_needs_friend",
                    TwohAscensionRequirements.settings().friendRange());
            case PASSWORDS -> Component.translatable("message.rotp_twoh.ascension_needs_passwords");
            case COURAGE -> Component.translatable("message.rotp_twoh.ascension_needs_courage");
            case PLACE -> placeMessage(player);
            case MOON -> {
                int nights = HeavenPlace.nightsUntilNewMoon(player.level());
                yield nights == 0
                        ? Component.translatable("message.rotp_twoh.ascension_needs_moon.tonight")
                        : Component.translatable("message.rotp_twoh.ascension_needs_moon", nights);
            }
            case NONE -> throw new IllegalArgumentException("No missing ascension requirement");
        };
    }

    private static Component placeMessage(Player player) {
        double distance = HeavenPlace.distance(player);
        if (!Double.isFinite(distance)) {
            return Component.translatable("message.rotp_twoh.ascension_needs_place.dimension",
                    HeavenPlace.x(), HeavenPlace.z(), DimensionNames.of(HeavenPlace.dimension().location()));
        }
        int remaining = (int) Math.ceil(distance - HeavenPlace.radius());
        return Component.translatable("message.rotp_twoh.ascension_needs_place",
                HeavenPlace.x(), HeavenPlace.z(), remaining);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return TwohAscensionRite.useDuration(user);
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack diary, int remaining) {
        if (user instanceof ServerPlayer player) {
            TwohAscensionRite.tick(player, diary);
        }
    }

    @Override
    public void releaseUsing(ItemStack diary, Level level, LivingEntity user, int remaining) {
        if (level.isClientSide() && user instanceof Player player
                && getUseDuration(diary, player) - remaining < 10) {
            TwohClientHooks.get().openDiary(player, player.getUsedItemHand());
        }
    }

    @Override
    public void onStopUsing(ItemStack diary, LivingEntity user, int remaining) {
        if (user instanceof ServerPlayer player) {
            TwohAscensionRite.cancelled(player);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack diary, Level level, LivingEntity user) {
        if (user instanceof ServerPlayer player) {
            TwohAscension.ascend(player, diary);
        }
        return diary;
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack diary, Slot slot, ClickAction action, Player player) {
        if (diary.getCount() != 1 || action != ClickAction.SECONDARY) {
            return false;
        }

        ItemStack target = slot.getItem();
        if (target.is(Items.NETHER_STAR)) {
            if (!hasStar(diary)) {
                ItemStack taken = slot.safeTake(1, 1, player);
                if (!taken.isEmpty()) {
                    diary.set(TwohItems.DIARY_STAR.get(), new DiaryStar(taken));
                }
            }
            return true;
        }
        if (target.isEmpty() && hasStar(diary)) {
            if (slot.safeInsert(star(diary)).isEmpty()) {
                diary.remove(TwohItems.DIARY_STAR.get());
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack diary, ItemStack other, Slot slot, ClickAction action,
            Player player, SlotAccess cursor) {
        if (diary.getCount() != 1 || action != ClickAction.SECONDARY || !slot.allowModification(player)) {
            return false;
        }

        if (other.is(Items.NETHER_STAR)) {
            if (!hasStar(diary)) {
                diary.set(TwohItems.DIARY_STAR.get(), new DiaryStar(other.split(1)));
            }
            return true;
        }
        if (other.isEmpty() && hasStar(diary)) {
            if (cursor.set(star(diary))) {
                diary.remove(TwohItems.DIARY_STAR.get());
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return SinnerSoulLedger.isComplete(stack) || super.isFoil(stack);
    }

    @Override
    public void appendHoverText(ItemStack diary, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        OptionalText.add(tooltip, Component.translatable("tooltip.rotp_twoh.dio_diary.souls",
                SinnerSoulLedger.effective(diary), SinnerQuotas.current().total()).withStyle(ChatFormatting.GRAY));
        ownerName(diary).ifPresent(name -> OptionalText.add(tooltip,
                Component.translatable("tooltip.rotp_twoh.dio_diary.owner", name).withStyle(ChatFormatting.GRAY)));
        OptionalText.add(tooltip, Component.translatable(hasStar(diary) ? "tooltip.rotp_twoh.dio_diary.star"
                : "tooltip.rotp_twoh.dio_diary.no_star").withStyle(ChatFormatting.GRAY));
        if (SinnerSoulLedger.isComplete(diary)) {
            OptionalText.add(tooltip,
                    Component.translatable("tooltip.rotp_twoh.dio_diary.complete").withStyle(ChatFormatting.GRAY));
        }
    }
}
