package rotp.addons.rokakaka;

import java.util.List;
import java.util.Optional;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import rotp.core.api.time.EntityTimeRates;

final class ExchangeItem extends Item {
    enum Kind {
        ORIGINAL(32), NEW(60), SAP(40), VIAL(24);

        final int ticks;

        Kind(int ticks) {
            this.ticks = ticks;
        }

        boolean fruit() {
            return this == ORIGINAL || this == NEW;
        }
    }

    static final FoodProperties FRUIT = food(Kind.ORIGINAL);
    final Kind kind;

    ExchangeItem(String path, Properties props) {
        this(switch (path) {
            case "rokakaka_fruit" -> Kind.ORIGINAL;
            case "new_rokakaka_fruit" -> Kind.NEW;
            case "mutated_rokakaka_branch" -> Kind.SAP;
            case "rokakaka_6251_vial" -> Kind.VIAL;
            default -> throw new IllegalArgumentException(path);
        }, props);
    }

    private ExchangeItem(Kind kind, Properties props) {
        super(kind.fruit() ? props.food(food(kind)) : props);
        this.kind = kind;
    }

    private static FoodProperties food(Kind kind) {
        return new FoodProperties(2, 0.1F, true, kind.ticks / 20.0F, Optional.empty(), List.of());
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return kind == Kind.ORIGINAL && Exchange.emergency(user) ? 24 : kind.ticks;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return kind.fruit() ? UseAnim.EAT : UseAnim.DRINK;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer && !Exchange.preflight(serverPlayer, kind)) {
            // The client already began the use it predicted. Nothing it receives otherwise would end it.
            ExchangeFeedback.refused(serverPlayer);
            return InteractionResultHolder.fail(stack);
        }
        if (kind == Kind.ORIGINAL && level.isClientSide() && !Exchange.needsOriginal(player)) {
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        if (player instanceof ServerPlayer server && player.isUsingItem()) {
            if (kind == Kind.ORIGINAL) {
                RokakakaState.get(server).rapidBite = Exchange.emergency(server);
                ExchangeFeedback.preview(server);
            } else if (kind == Kind.NEW) {
                ExchangeFeedback.update(server, Pairings.preview(server));
            }
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        if (level.isClientSide()) return;
        if (!(user instanceof ServerPlayer player) || EntityTimeRates.isPersonallyFrozen(user)
                || kind == Kind.SAP && !Exchange.preflight(player, kind)) {
            user.stopUsingItem();
            return;
        }
        if (kind == Kind.NEW) {
            var contact = Pairings.preview(player);
            ExchangeFeedback.update(player, contact);
            if (contact.mode() == ExchangeFeedback.Lock.TRANSFER
                    || contact.mode() == ExchangeFeedback.Lock.FUSION) {
                Exchange.contactParticles(player, contact.target(), remaining);
            }
        }
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity user, int remaining) {
        if (user instanceof ServerPlayer player) {
            if (kind == Kind.NEW) ExchangeFeedback.clear(player);
            if (kind == Kind.ORIGINAL) RokakakaState.get(player).rapidBite = false;
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!(user instanceof ServerPlayer player) || stack.isEmpty() || !Exchange.preflight(player, kind)) return stack;
        if (kind == Kind.NEW) {
            // The same hand and stack must still be present when the end-of-tick resolver commits the match.
            Pairings.enqueue(player, player, player.getUsedItemHand(), stack);
            return stack;
        }
        if (kind == Kind.SAP) return Exchange.sap(player, stack);
        player.awardStat(Stats.ITEM_USED.get(this));
        RokakakaState.get(player).lastUseGameTime = level.getGameTime();
        if (kind == Kind.ORIGINAL) {
            stack.consume(1, player);
            Exchange.nourish(player);
            Exchange.original(player, RokakakaState.get(player).rapidBite);
            ExchangeFeedback.moment(ExchangeFeedback.Kind.ORIGINAL, player, player);
            return stack;
        }
        Exchange.vial(player);
        ExchangeFeedback.moment(ExchangeFeedback.Kind.ORIGINAL, player, player);
        return ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE));
    }
}
