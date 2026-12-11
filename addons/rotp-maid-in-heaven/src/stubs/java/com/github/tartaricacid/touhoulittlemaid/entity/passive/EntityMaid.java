package com.github.tartaricacid.touhoulittlemaid.entity.passive;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

/** Compile-time stand-in for Touhou Little Maid 1.5.3: only the members RotP Maid in Heaven uses; not packaged. */
public class EntityMaid extends TamableAnimal {
    public boolean guiOpening;

    protected EntityMaid(EntityType<EntityMaid> type, Level level) {
        super(type, level);
        throw new UnsupportedOperationException();
    }

    public EntityMaid(Level level) {
        this(null, level);
    }

    public IMaidTask getTask() {
        throw new UnsupportedOperationException();
    }

    public void setTask(IMaidTask task) {
        throw new UnsupportedOperationException();
    }

    public CombinedInvWrapper getAvailableBackpackInv() {
        throw new UnsupportedOperationException();
    }

    public boolean openMaidGui(Player player, int tabIndex) {
        throw new UnsupportedOperationException();
    }

    @Override
    public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob otherParent) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean isFood(ItemStack stack) {
        throw new UnsupportedOperationException();
    }
}
