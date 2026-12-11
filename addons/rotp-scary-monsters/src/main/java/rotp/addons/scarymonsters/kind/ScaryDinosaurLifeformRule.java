package rotp.addons.scarymonsters.kind;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import rotp.addons.scarymonsters.ScaryMonstersAddon;
import rotp.addons.scarymonsters.entity.ScaryDinosaurEntity;
import rotp.core.api.creature.LifeformKindRule;
import rotp.core.api.creature.LifeformKindRules;
import rotp.core.impl.stands.goldexperience.GECreatedLifeformEffect;
import rotp.core.powersystem.standpower.type.SummonedStand;
import rotp.core.util.mc.entitysubtype.EntitySubtype;
import rotp.core.util.mc.entitysubtype.EntityTypeToInstance;

public final class ScaryDinosaurLifeformRule implements LifeformKindRule {
    private ScaryDinosaurLifeformRule() {}

    public static void register(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            var rule = new ScaryDinosaurLifeformRule();
            LifeformKindRules.register(ScaryMonstersAddon.DINOSAUR.get(), rule);
            LifeformKindRules.register(ScaryMonstersAddon.FLYING_DINOSAUR.get(), rule);
            LifeformKindRules.register(ScaryMonstersAddon.AQUATIC_DINOSAUR.get(), rule);
        });
    }

    @Override
    public boolean isCreature(Entity entity) {
        if (!(entity instanceof ScaryDinosaurEntity dinosaur)) return false;
        if (dinosaur.hasPossessedPlayer() || hasSavedCreature(dinosaur)
                || GECreatedLifeformEffect.hasBirthStamp(dinosaur)) return true;
        return dinosaur.getKind().list() == DinosaurKind.KindList.LIVING
                && !dinosaur.hasObjectSource() && !dinosaur.isAttackBorn();
    }

    private static boolean hasSavedCreature(ScaryDinosaurEntity dinosaur) {
        // Object dinosaurs can also carry an entity snapshot, such as a minecart or armor stand.
        EntityType<?> type = EntityType.by(dinosaur.getSourceEntityNbt()).orElse(null);
        if (type == null) return false;
        Entity source = EntityTypeToInstance.getEntityInstance(EntitySubtype.base(type), dinosaur.level());
        return source instanceof LivingEntity && !(source instanceof ArmorStand) && !(source instanceof SummonedStand);
    }
}
