package com.github.tartaricacid.touhoulittlemaid.entity.passive;

import com.github.tartaricacid.touhoulittlemaid.inventory.handler.BaubleItemHandler;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Compile-only subset of Touhou Little Maid 1.5.3. */
public abstract class EntityMaid extends TamableAnimal {
    protected EntityMaid(EntityType<EntityMaid> type, Level level) {
        super(type, level);
    }

    public abstract BaubleItemHandler getMaidBauble();
    public abstract ItemStackHandler getMaidInv();
    public abstract ItemStackHandler getHideInv();
    public abstract ItemStackHandler getTaskInv();
}
