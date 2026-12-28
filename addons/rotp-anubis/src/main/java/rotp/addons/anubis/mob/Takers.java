package rotp.addons.anubis.mob;

import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.anubis.AnubisAddon;
import rotp.addons.anubis.api.Outcome;
import rotp.addons.anubis.api.SwordStacks;
import rotp.addons.anubis.grip.Grips;
import rotp.addons.anubis.ground.GroundKeeper;
import rotp.addons.anubis.ground.LooseBlade;
import rotp.core.api.creature.CreatureBonds;
import rotp.core.init.ModStatusEffects;

/** Which creatures the spirit takes: hostile ones with hands, and villagers nobody has a name for or has traded with. */
@EventBusSubscriber(modid = AnubisAddon.MOD_ID)
final class Takers {
    static final TagKey<EntityType<?>> TAKEN_BY_THE_SWORD = TagKey.create(Registries.ENTITY_TYPE, AnubisAddon.id("taken_by_the_sword"));
    private static final int LEVEL_OF_A_NEW_VILLAGER = 1;
    /** So long it leaves alone whom it has just let go. */
    private static final int FREE_FOR_TICKS = 60 * 20;

    private Takers() {}

    static boolean canTake(Mob mob) {
        if (!mob.isAlive() || mob.isRemoved() || mob.isNoAi() || mob.isBaby() || mob.hasCustomName() || mob.isLeashed()
                || mob.isPassenger() || mob.isVehicle() || mob.level().getDifficulty() == Difficulty.PEACEFUL || Grips.of(mob) != null
                || CreatureBonds.isBonded(mob) || ModStatusEffects.isStunned(mob) || hasLetGoWithin(mob, FREE_FOR_TICKS)) {
            return false;
        }
        return mob instanceof Villager villager ? isAStranger(villager) : mob.getType().is(TAKEN_BY_THE_SWORD);
    }

    private static boolean isAStranger(Villager villager) {
        return villager.getVillagerXp() == 0 && villager.getVillagerData().getLevel() == LEVEL_OF_A_NEW_VILLAGER
                && !villager.isTrading() && !villager.isSleeping();
    }

    static boolean hasLetGoWithin(Mob mob, int ticks) {
        Long letGo = mob.getExistingDataOrNull(MobSetup.LET_GO.get());
        return letGo != null && mob.level().getGameTime() - letGo < ticks;
    }

    /**
     * The sword goes from the ground into its hand. What it had there falls or is gone, as when it takes up anything else. A villager
     * leaves off whatever they are at before that: some habits empty the hand when they end, and those of other mods ask nobody.
     */
    static Outcome takeUp(Mob mob, LooseBlade standing) {
        if (mob instanceof Villager villager) {
            TakenVillager.quiet((ServerLevel) villager.level(), villager);
        }
        ItemStack before = mob.getMainHandItem();
        mob.dropPreservedEquipment(stack -> stack == before);
        boolean stillHasIt = mob.getMainHandItem() == before;
        mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Outcome taken = GroundKeeper.takeUp(mob, standing);
        if (taken.done()) {
            Carriers.note(mob);
            return taken;
        }
        if (stillHasIt) {
            mob.setItemInHand(InteractionHand.MAIN_HAND, before);
        }
        if (mob instanceof Villager villager) {
            TakenVillager.wake(villager);
        }
        return taken;
    }

    // -- The sword that stands in the ground calls them -------------------------------------------------------------------

    @SubscribeEvent
    static void onSwordTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LooseBlade blade) || blade.level().isClientSide()) {
            return;
        }
        if (isAwake(blade)) {
            blade.getData(MobSetup.CALL).tick(blade);
        } else {
            endCall(blade);
        }
    }

    /** In its scabbard it sleeps on the ground as well, and steel without the spirit has nothing to call with. */
    private static boolean isAwake(LooseBlade blade) {
        return blade.isBare() && SwordStacks.identity(blade.sword()) != null;
    }

    @SubscribeEvent
    static void onSwordGone(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof LooseBlade blade) {
            endCall(blade);
        }
    }

    /** Nothing when it has not called. */
    private static void endCall(LooseBlade blade) {
        Call call = blade.removeData(MobSetup.CALL.get());
        if (call != null) {
            call.fallSilent();
        }
    }
}
