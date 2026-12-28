package rotp.addons.maidinheaven.compat.tlm;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.datafixers.util.Pair;

import rotp.addons.maidinheaven.MaidInHeavenAddon;
import rotp.addons.maidinheaven.ops.MihMaids;
import rotp.core.init.ModItems;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.item.ItemStack;

/**
 * The Maid in Heaven job: listed for every maid, taken by one whose Stand is in jobStands (Whitesnake's family by
 * default). It does no work of its own (her AI is her idle AI); it is where her panel lives, and its one behaviour puts
 * her back to idle when her Stand leaves the family.
 */
public final class MihTask implements IMaidTask {
    public static final ResourceLocation UID = MaidInHeavenAddon.id("maid_in_heaven");
    public static final MihTask INSTANCE = new MihTask();

    private MihTask() {}

    public static boolean isMihJob(Mob mob) {
        return mob instanceof EntityMaid maid && maid.getTask() != null && UID.equals(maid.getTask().getUid());
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public ItemStack getIcon() {
        return new ItemStack(ModItems.STAND_DISC.get());
    }

    @Nullable
    @Override
    public SoundEvent getAmbientSound(EntityMaid maid) {
        return null;
    }

    // mutable: Touhou Little Maid adds to the lists it is given
    @Override
    public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(EntityMaid maid) {
        List<Pair<Integer, BehaviorControl<? super EntityMaid>>> tasks = new ArrayList<>();
        tasks.add(Pair.of(5, new MihJobGuard()));
        return tasks;
    }

    // the server's real rule: TLM's job switch asks it before setTask
    @Override
    public boolean isEnable(EntityMaid maid) {
        return MihMaids.hasJobStand(maid);
    }

    // the client's job list shows it to every maid, off and with its condition until her Stand suits it
    @Override
    public boolean isHidden(EntityMaid maid) {
        return false;
    }

    @Override
    public List<Pair<String, Predicate<EntityMaid>>> getEnableConditionDesc(EntityMaid maid) {
        List<Pair<String, Predicate<EntityMaid>>> conditions = new ArrayList<>();
        conditions.add(Pair.of("whitesnake", MihMaids::hasJobStand));
        return conditions;
    }

    @Override
    public MenuProvider getTaskConfigGuiProvider(EntityMaid maid) {
        return TlmCompat.panelProvider(maid);
    }
}
