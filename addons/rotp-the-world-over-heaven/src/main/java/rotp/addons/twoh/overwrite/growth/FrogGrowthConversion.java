package rotp.addons.twoh.overwrite.growth;

import java.util.Map;
import java.util.WeakHashMap;

import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.frog.Tadpole;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

@EventBusSubscriber(modid = TheWorldOverHeavenAddon.MOD_ID)
public final class FrogGrowthConversion {
    private static final String FROG_VARIANT = "rotp_twoh:overwritten_frog_variant";
    private static final Map<Frog, Tadpole> NATURAL_GROWTH = new WeakHashMap<>();

    private FrogGrowthConversion() {}

    @Nullable
    static Tadpole revert(ServerLevel level, Frog frog) {
        if (!EventHooks.canLivingConvert(frog, EntityType.TADPOLE, timer -> {})) return null;
        Tadpole tadpole = EntityType.TADPOLE.create(level);
        if (tadpole == null) return null;
        tadpole.copyPosition(frog);
        copyState(frog, tadpole);
        frog.getVariant().unwrapKey().ifPresent(key ->
                tadpole.getPersistentData().putString(FROG_VARIANT, key.location().toString()));
        return replace(level, frog, tadpole) ? tadpole : null;
    }

    @Nullable
    static Frog mature(ServerLevel level, Tadpole tadpole) {
        if (!EventHooks.canLivingConvert(tadpole, EntityType.FROG, timer -> {})) return null;
        Frog frog = EntityType.FROG.create(level);
        if (frog == null) return null;
        frog.copyPosition(tadpole);
        frog.finalizeSpawn(level, level.getCurrentDifficultyAt(frog.blockPosition()), MobSpawnType.CONVERSION, null);
        restoreFrog(tadpole, frog);
        frog.fudgePositionAfterSizeChange(tadpole.getDimensions(tadpole.getPose()));
        return replace(level, tadpole, frog) ? frog : null;
    }

    private static boolean replace(ServerLevel level, Mob source, Mob replacement) {
        if (!level.addFreshEntity(replacement)) return false;
        var vehicle = source.getVehicle();
        if (vehicle != null) {
            source.stopRiding();
            replacement.startRiding(vehicle, true);
        }
        source.setLeashData(null);
        EventHooks.onLivingConvert(source, replacement);
        source.discard();
        return true;
    }

    private static void copyState(Mob source, Mob replacement) {
        replacement.setDeltaMovement(source.getDeltaMovement());
        replacement.setCustomName(source.getCustomName());
        replacement.setCustomNameVisible(source.isCustomNameVisible());
        // The NoAI flag is not TWOH's to write: a mob that had it is left without goals and behaviors instead.
        if (source.isNoAi()) replacement.removeFreeWill();
        replacement.setSilent(source.isSilent());
        replacement.setInvulnerable(source.isInvulnerable());
        replacement.setCanPickUpLoot(source.canPickUpLoot());
        replacement.setHealth(replacement.getMaxHealth() * (source.getHealth() / source.getMaxHealth()));
        if (source.isPersistenceRequired()) replacement.setPersistenceRequired();
        source.getTags().forEach(replacement::addTag);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            replacement.setItemSlot(slot, source.getItemBySlot(slot).copy());
        }
        replacement.setLeashData(source.getLeashData());
        replacement.getPersistentData().merge(source.getPersistentData());
    }

    private static void restoreFrog(Tadpole tadpole, Frog frog) {
        copyState(tadpole, frog);
        var key = ResourceLocation.tryParse(tadpole.getPersistentData().getString(FROG_VARIANT));
        if (key != null) BuiltInRegistries.FROG_VARIANT.getHolder(key).ifPresent(frog::setVariant);
        frog.getPersistentData().remove(FROG_VARIANT);
    }

    @SubscribeEvent
    public static void onConversion(LivingConversionEvent.Post event) {
        if (event.getEntity() instanceof Tadpole tadpole && event.getOutcome() instanceof Frog frog
                && tadpole.level() instanceof ServerLevel && !frog.isAddedToLevel()
                && tadpole.getPersistentData().contains(FROG_VARIANT)) {
            // In 1.21.1 Tadpole posts this before Frog.finalizeSpawn picks its biome variant.
            NATURAL_GROWTH.put(frog, tadpole);
        }
    }

    @SubscribeEvent
    public static void onFrogJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof Frog frog && event.getLevel() instanceof ServerLevel) {
            Tadpole tadpole = NATURAL_GROWTH.remove(frog);
            if (tadpole != null) restoreFrog(tadpole, frog);
        }
    }
}
