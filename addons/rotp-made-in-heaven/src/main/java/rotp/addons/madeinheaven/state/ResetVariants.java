package rotp.addons.madeinheaven.state;

import java.util.List;

import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Markings;
import net.minecraft.world.entity.animal.horse.Variant;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.trading.MerchantOffers;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.registries.datamaps.DataMapType;
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent;
import org.slf4j.Logger;
import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.core.subsystems.history.copy.ForeignCode;
import rotp.core.util.mod.LogOnce;

/** Data packs map a mob type to an in-place reroll or a replacement monster type. */
public final class ResetVariants {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation REROLL = MadeInHeavenAddon.id("reroll");
    private static final DataMapType<EntityType<?>, ResourceLocation> RULES = DataMapType.builder(
            MadeInHeavenAddon.id("reset_variants"), Registries.ENTITY_TYPE, ResourceLocation.CODEC).build();

    private ResetVariants() {}

    public static void register(RegisterDataMapTypesEvent event) {
        event.register(RULES);
    }

    static boolean listed(Mob mob) {
        return mob.getType().builtInRegistryHolder().getData(RULES) != null;
    }

    static void change(ServerLevel level, Mob mob, int generation) {
        ResourceLocation rule = mob.getType().builtInRegistryHolder().getData(RULES);
        if (rule == null || !NatureRerollService.guard(mob, true).allows()) {
            return;
        }
        if (!REROLL.equals(rule)) {
            replace(level, mob, rule);
            return;
        }
        long seed = RerollRules.seed(mob.getUUID(), generation);
        RerollRules.Draws draws = new RerollRules.Draws(seed);
        if (mob instanceof Villager villager) {
            changeVillager(level, villager, draws);
        }
        else if (mob instanceof Wolf wolf) {
            wolf.setVariant(other(level.registryAccess().registryOrThrow(Registries.WOLF_VARIANT),
                    wolf.getVariant().value(), draws));
        }
        else if (mob instanceof Frog frog) {
            frog.setVariant(other(BuiltInRegistries.FROG_VARIANT, frog.getVariant().value(), draws));
        }
        else if (mob instanceof Fox fox) {
            fox.setVariant(fox.getVariant() == Fox.Type.RED ? Fox.Type.SNOW : Fox.Type.RED);
        }
        else if (mob instanceof Horse horse) {
            NatureRerollService.setHorse(horse,
                    Variant.valueOf(other(RerollRules.HORSE_COATS, horse.getVariant().name(), draws)),
                    Markings.valueOf(other(RerollRules.HORSE_MARKINGS, horse.getMarkings().name(), draws)));
        }
        else if (mob instanceof Rabbit rabbit && rabbit.getVariant() != Rabbit.Variant.EVIL) {
            rabbit.setVariant(Rabbit.Variant.valueOf(
                    other(RerollRules.RABBIT_NATURAL, rabbit.getVariant().name(), draws)));
        }
        else {
            RerollRules.Kind kind = NatureRerollService.kindOf(mob);
            if (kind != null) {
                NatureRerollService.changeLook(mob, kind, seed);
            }
        }
    }

    private static String other(List<String> choices, String current, RerollRules.Draws draws) {
        int skip = choices.indexOf(current);
        int index = draws.nextInt(choices.size() - (skip < 0 ? 0 : 1));
        return choices.get(skip >= 0 && index >= skip ? index + 1 : index);
    }

    private static <T> Holder<T> other(Registry<T> registry, T current, RerollRules.Draws draws) {
        int start = draws.nextInt(registry.size());
        for (int i = 0; i < registry.size(); i++) {
            Holder<T> choice = registry.getHolder((start + i) % registry.size()).orElse(null);
            if (choice != null && choice.value() != current && choice.value() != VillagerProfession.NONE
                    && choice.value() != VillagerProfession.NITWIT) {
                return choice;
            }
        }
        return registry.wrapAsHolder(current);
    }

    private static void changeVillager(ServerLevel level, Villager villager, RerollRules.Draws draws) {
        VillagerData before = villager.getVillagerData();
        VillagerData after = before.setType(other(BuiltInRegistries.VILLAGER_TYPE, before.getType(), draws).value());
        if (villager.isBaby()) {
            villager.setVillagerData(after);
            return;
        }
        // Changing profession clears vanilla's offers. Keep earned trades, including uses and demand.
        MerchantOffers earned = villager.getVillagerXp() > 0 || before.getLevel() > 1 || villager.isTrading()
                ? villager.getOffers() : null;
        villager.releasePoi(MemoryModuleType.JOB_SITE);
        villager.releasePoi(MemoryModuleType.POTENTIAL_JOB_SITE);
        villager.getBrain().eraseMemory(MemoryModuleType.JOB_SITE);
        villager.getBrain().eraseMemory(MemoryModuleType.POTENTIAL_JOB_SITE);
        villager.setVillagerData(after.setProfession(other(BuiltInRegistries.VILLAGER_PROFESSION,
                before.getProfession(), draws).value()));
        if (earned != null) {
            villager.setOffers(earned);
        }
        villager.refreshBrain(level);
    }

    private static void replace(ServerLevel level, Mob mob, ResourceLocation destination) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(destination).orElse(null);
        if (!(mob instanceof Monster) || type == null || type == mob.getType() || type.is(ResetOrbit.IMMUNE)
                || type.getCategory() != MobCategory.MONSTER || !(type.create(level) instanceof Monster replacement)) {
            return;
        }
        @SuppressWarnings("unchecked")
        EntityType<? extends LivingEntity> target = (EntityType<? extends LivingEntity>) type;
        if (!EventHooks.canLivingConvert(mob, target, ignored -> {})) {
            return;
        }
        // Mob.convertTo discards the original even when a spawn listener rejects the replacement.
        // Copy compatible state (equipment, effects, NoAI, health) and keep the original until admission succeeds.
        boolean copied = ForeignCode.run(() -> {
            CompoundTag saved = mob.saveWithoutId(new CompoundTag());
            saved.remove("UUID");
            replacement.load(saved);
        }, failure -> LogOnce.warn(LOGGER, mob.getType(), "{} cannot be turned into {} at a reset and stays what it is",
                EntityType.getKey(mob.getType()), destination, failure));
        if (copied && level.addFreshEntity(replacement)) {
            mob.discard();
            EventHooks.onLivingConvert(mob, replacement);
        }
    }
}
