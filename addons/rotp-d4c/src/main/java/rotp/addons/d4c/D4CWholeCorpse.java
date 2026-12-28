package rotp.addons.d4c;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.Util;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import rotp.addons.d4c.D4CCorpseRegistry.State;
import rotp.core.api.stand.SaintCorpseHolders;
import rotp.core.api.stand.StandSlots;
import rotp.core.powersystem.standpower.StandInstance;

/**
 * Tells the core who has the whole corpse, carried or taken in, and lets one part of it fall where they would have died
 * (owner, R775). What a Love Train runs with is still the corpse of whoever it was taken from, its user or its vessel, and of
 * nobody else; it comes back to them first, as at a death.
 */
final class D4CWholeCorpse implements SaintCorpseHolders.Corpse {
    static final double FALL_RADIUS_BLOCKS = 2.0D;
    // half an item's width, and a little
    private static final double WALL_GAP_BLOCKS = 0.2D;

    private D4CWholeCorpse() {}

    static void register() {
        SaintCorpseHolders.register(D4CAddon.id("saint_corpse"), new D4CWholeCorpse());
    }

    @Override
    public boolean isWholeWith(LivingEntity body) {
        if (D4CLoveTrainManga.runsWithCorpseOf(body) != null) return true;
        if (!(body instanceof Player player)) return D4CNpcCustody.countParts(body) == D4CSaintCorpse.parts().size();
        var parts = new LinkedHashSet<>(D4CSaintCorpse.absorbed(player));
        for (Place place : places(player)) {
            ItemStack stack = place.stack;
            if (!D4CSaintCorpse.isCorpse(stack) || !D4CPhase2BService.countsAsRealCorpse(player, stack)) continue;
            if (D4CCorpseRegistry.isWrapper(stack.getItem())) {
                D4CCorpseRegistry.wrappedKinds(stack.getItem()).forEach(item -> parts.add(D4CSaintCorpse.id(item)));
            } else parts.add(D4CSaintCorpse.id(stack.getItem()));
        }
        return D4CSaintCorpse.parts().stream().allMatch(item -> parts.contains(D4CSaintCorpse.id(item)));
    }

    @Override
    public boolean dropOnePart(LivingEntity body) {
        // The owner, R775: it saves no user of The World Over Heaven, and they lose no part by it.
        if (holdsTheWorldOverHeaven(body)) return false;
        ServerPlayer train = D4CLoveTrainManga.runsWithCorpseOf(body);
        if (train != null) D4CPhase2BService.endMangaLoveTrain(train, null, true);
        Vec3 at = placeAround(body);
        // One the registry does not let go of must not cost the life the nine others could save.
        return Util.toShuffledList(D4CSaintCorpse.parts().stream(), body.getRandom()).stream().anyMatch(part ->
                body instanceof ServerPlayer player ? dropFrom(player, part, at) : D4CNpcCustody.dropPart(body, part, at));
    }

    static boolean holdsTheWorldOverHeaven(LivingEntity body) {
        return StandSlots.powers(body).stream().anyMatch(power -> power.getStandInstance().map(StandInstance::getStandId)
                .filter(D4CCompanionAwakening.TWOH::equals).isPresent());
    }

    private static Vec3 placeAround(LivingEntity body) {
        RandomSource random = body.getRandom();
        double angle = random.nextDouble() * Math.TAU;
        double distance = FALL_RADIUS_BLOCKS * Math.sqrt(random.nextDouble());
        Vec3 away = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
        Vec3 middle = body.position().add(0.0D, body.getBbHeight() / 2.0D, 0.0D);
        var wall = body.level().clip(new ClipContext(middle, middle.add(away.scale(distance + WALL_GAP_BLOCKS)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
        if (wall.getType() != HitResult.Type.MISS) {
            distance = Math.max(0.0D, middle.distanceTo(wall.getLocation()) - WALL_GAP_BLOCKS);
        }
        return middle.add(away.scale(distance));
    }

    private static boolean dropFrom(ServerPlayer player, Item part, Vec3 at) {
        var registry = D4CCorpseRegistry.get(player.server);
        boolean fallen = dropFromBody(player, part, at, registry)
                || places(player).stream().filter(place -> D4CCorpseRegistry.holds(place.stack, part))
                        // a loose one before a wrapper is opened for it
                        .sorted(Comparator.comparing(place -> D4CCorpseRegistry.isWrapper(place.stack.getItem())))
                        .anyMatch(place -> registry.dropPartOf(player, place.stack, part, at, place.empty));
        if (fallen) D4CCorpseEvents.refreshHeld(player);
        return fallen;
    }

    private static boolean dropFromBody(ServerPlayer player, Item part, Vec3 at, D4CCorpseRegistry registry) {
        if (!D4CSaintCorpse.hasAbsorbed(player, part)) return false;
        boolean enforced = D4CCorpseRegistry.enforced(player.server);
        if (enforced && registry.body(part, player.getUUID()) == null) registry.absorbed(player, Set.of(part));
        var entry = registry.body(part, player.getUUID());
        if (entry == null ? enforced : entry.state() != State.ABSORBED) return false;
        if (!registry.dropStraight(player.serverLevel(), at, new ItemStack(part), entry)) return false;
        var remaining = new LinkedHashSet<>(D4CSaintCorpse.absorbed(player));
        remaining.remove(D4CSaintCorpse.id(part));
        D4CSaintCorpse.setAbsorbed(player, remaining);
        return true;
    }

    record Place(ItemStack stack, Runnable empty) {}

    // Those that wait for room too: that is where a Love Train leaves the corpse of somebody dying.
    static List<Place> places(Player player) {
        List<Place> places = new ArrayList<>();
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            int index = slot;
            places.add(new Place(inventory.getItem(slot), () -> inventory.setItem(index, ItemStack.EMPTY)));
        }
        var menu = player.containerMenu;
        places.add(new Place(menu.getCarried(), () -> menu.setCarried(ItemStack.EMPTY)));
        if (player instanceof ServerPlayer serverPlayer) {
            for (ItemStack waiting : D4CCorpseEvents.corpseReturns(serverPlayer)) {
                places.add(new Place(waiting, () -> D4CCorpseEvents.forgetReturn(serverPlayer, waiting)));
            }
        }
        return places;
    }
}
