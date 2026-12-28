package rotp.addons.twoh.overwrite.past;

import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.monster.Bogged;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.AnimalTameEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.TradeWithVillagerEvent;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TheWorldOverHeavenAddon;
import rotp.addons.twoh.overwrite.past.PastDeed.Fed;
import rotp.addons.twoh.overwrite.past.PastDeed.Milked;
import rotp.addons.twoh.overwrite.past.PastDeed.Named;
import rotp.addons.twoh.overwrite.past.PastDeed.Shorn;
import rotp.addons.twoh.overwrite.past.PastDeed.Tamed;
import rotp.addons.twoh.overwrite.past.PastDeed.Traded;

/**
 * What a hand did to a being: food, shears, a bucket, a name tag, taming, a deal. Most of these have no event that comes
 * afterwards, so the being is compared before the touch and at the end of the tick.
 */
@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
final class PastCare {
    /** Feeding makes a young one grow by more than the time that passes meanwhile. */
    private static final int LEAST_GROWTH_TICKS = 10;
    private static final Set<UUID> TENDED = new HashSet<>();
    @Nullable private static Player eater;
    private static int foodBefore;
    private static float saturationBefore;

    private record Condition(boolean tame, int loveTicks, int ageTicks, float health, int temper, boolean coat,
            @Nullable Component name, boolean stays) {
        static Condition of(LivingEntity being) {
            return new Condition(being instanceof TamableAnimal tamable && tamable.isTame()
                    || being instanceof AbstractHorse horse && horse.isTamed(), being instanceof Animal animal ? animal.getInLoveTime() : 0,
                    being instanceof AgeableMob ageable ? ageable.getAge() : 0, being.getHealth(),
                    being instanceof AbstractHorse horse ? horse.getTemper() : 0, hasCoat(being), being.getCustomName(),
                    being instanceof Mob mob && mob.isPersistenceRequired());
        }
    }

    private PastCare() {}

    static void forget() {
        TENDED.clear();
        eater = null;
    }

    /** Whether the healing that comes now is part of a meal somebody gives it. */
    static boolean isTended(LivingEntity being) {
        return !TENDED.isEmpty() && TENDED.contains(being.getUUID());
    }

    /** Its wool, its pumpkin or its mushrooms: what shears take and time or a rewrite gives back. */
    static boolean hasCoat(LivingEntity being) {
        return switch (being) {
            case Sheep sheep -> !sheep.isSheared();
            case SnowGolem golem -> golem.hasPumpkin();
            case Bogged bogged -> !bogged.isSheared();
            default -> false;
        };
    }

    /** Gives it that, or takes it away without anything falling. */
    static void coat(LivingEntity being, boolean coat) {
        switch (being) {
            case Sheep sheep -> sheep.setSheared(!coat);
            case SnowGolem golem -> golem.setPumpkin(coat);
            case Bogged bogged -> bogged.setSheared(!coat);
            default -> {}
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void touched(PlayerInteractEvent.EntityInteract event) {
        ItemStack held = event.getItemStack().copy();
        if (held.isEmpty() || !(event.getTarget() instanceof LivingEntity being) || !PastWatch.watches(being)) return;
        Condition before = Condition.of(being);
        Player player = event.getEntity();
        InteractionHand hand = event.getHand();
        TENDED.add(being.getUUID());
        PastWatch.later(() -> {
            TENDED.remove(being.getUUID());
            if (being.isAlive()) compare(being, before, Condition.of(being), player, hand, held);
        });
    }

    private static void compare(LivingEntity being, Condition before, Condition now, Player player, InteractionHand hand, ItemStack held) {
        Optional<PastBeing> by = Optional.of(PastBeing.of(player));
        if (held.is(Items.NAME_TAG)) {
            if (now.name() != null && !Objects.equals(before.name(), now.name())) {
                PastLogs.add(being, by, new Named(now.name(), before.stays()));
            }
            return;
        }
        if (before.coat() && !now.coat()) {
            PastLogs.add(being, by, new Shorn());
            return;
        }
        if (held.is(Items.BUCKET)) {
            ItemStack left = player.getItemInHand(hand);
            boolean filled = !left.is(Items.BUCKET) || left.getCount() < held.getCount() || player.hasInfiniteMaterials();
            if (filled && !being.isBaby() && (being instanceof Cow || being instanceof Goat)) PastLogs.add(being, by, new Milked());
            return;
        }
        // A new owner's animal gets a stronger body, which is no meal.
        if (before.tame() != now.tame()) return;
        boolean courting = before.loveTicks() <= 0 && now.loveTicks() > 0;
        int growthTicks = before.ageTicks() < 0 && now.ageTicks() - before.ageTicks() >= LEAST_GROWTH_TICKS
                ? now.ageTicks() - before.ageTicks() : 0;
        float healed = Math.max(0, now.health() - before.health());
        int temper = Math.max(0, now.temper() - before.temper());
        if (courting || growthTicks > 0 || healed > 0 || temper > 0) {
            PastLogs.add(being, by, new Fed(held.copyWithCount(1), 0, 0, healed, growthTicks, temper, courting));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void tamed(AnimalTameEvent event) {
        Animal animal = event.getAnimal();
        if (!PastWatch.watches(animal)) return;
        PastBeing tamer = PastBeing.of(event.getTamer());
        PastWatch.later(() -> {
            if (animal.isAlive() && (!(animal instanceof OwnableEntity ownable) || tamer.id().equals(ownable.getOwnerUUID()))) {
                PastLogs.add(animal, Optional.of(tamer), new Tamed());
            }
        });
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void traded(TradeWithVillagerEvent event) {
        if (PastWatch.watches(event.getAbstractVillager())) {
            PastLogs.add(event.getAbstractVillager(), Optional.of(PastBeing.of(event.getEntity())), new Traded(1));
        }
    }

    /** The last bite is about to go down; the event after it no longer knows how hungry the player was. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void eats(LivingEntityUseItemEvent.Tick event) {
        if (event.getDuration() > 1 || !(event.getEntity() instanceof Player player) || !PastWatch.watches(player)) return;
        eater = player;
        foodBefore = player.getFoodData().getFoodLevel();
        saturationBefore = player.getFoodData().getSaturationLevel();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void ate(LivingEntityUseItemEvent.Finish event) {
        if (eater == null || event.getEntity() != eater) return;
        Player player = eater;
        eater = null;
        int food = player.getFoodData().getFoodLevel() - foodBefore;
        float saturation = player.getFoodData().getSaturationLevel() - saturationBefore;
        if (event.getItem().has(DataComponents.FOOD) && (food > 0 || saturation > 0)) {
            PastLogs.add(player, Optional.empty(), new Fed(event.getItem().copyWithCount(1), food, saturation, 0, 0, 0, false));
        }
    }
}
