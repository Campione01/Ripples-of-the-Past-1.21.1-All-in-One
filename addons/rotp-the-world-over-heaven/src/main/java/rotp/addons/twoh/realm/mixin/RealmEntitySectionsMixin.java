package rotp.addons.twoh.realm.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelEntityGetterAdapter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelEntityGetterAdapter.class)
public interface RealmEntitySectionsMixin {
    @Accessor("sectionStorage")
    EntitySectionStorage<Entity> rotp_twoh$realmSections();
}
