package rotp.addons.twoh.overwrite.past;

import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import rotp.addons.twoh.overwrite.past.mixin.PastTraderAccess;

/**
 * What a trader deals in, and how far it has come with it.
 *
 * @param data a villager's trade and rank; empty for a trader that has none
 * @param offers empty while nobody has asked for them
 */
record PastTrade(Optional<VillagerData> data, int experience, Optional<MerchantOffers> offers, Optional<GlobalPos> workplace) {
    static final Codec<PastTrade> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            VillagerData.CODEC.optionalFieldOf("data").forGetter(PastTrade::data),
            Codec.INT.optionalFieldOf("experience", 0).forGetter(PastTrade::experience),
            MerchantOffers.CODEC.optionalFieldOf("offers").forGetter(PastTrade::offers),
            GlobalPos.CODEC.optionalFieldOf("workplace").forGetter(PastTrade::workplace)
    ).apply(instance, PastTrade::new));

    static PastTrade of(AbstractVillager trader) {
        Optional<MerchantOffers> offers = Optional.ofNullable(((PastTraderAccess) trader).twoh$offers()).map(MerchantOffers::copy);
        return trader instanceof Villager villager ? new PastTrade(Optional.of(villager.getVillagerData()), villager.getVillagerXp(), offers,
                villager.getBrain().getMemory(MemoryModuleType.JOB_SITE)) : new PastTrade(Optional.empty(), 0, offers, Optional.empty());
    }

    /** The same trader before it took anything up. */
    PastTrade before() {
        return new PastTrade(data.map(now -> now.setProfession(VillagerProfession.NONE).setLevel(VillagerData.MIN_VILLAGER_LEVEL)), 0,
                Optional.empty(), Optional.empty());
    }

    /** Whether somebody has dealt with it in this trade. */
    boolean isUsed() {
        return experience > 0 || data.filter(now -> now.getLevel() > VillagerData.MIN_VILLAGER_LEVEL).isPresent()
                || offers.stream().flatMap(MerchantOffers::stream).mapToInt(MerchantOffer::getUses).anyMatch(uses -> uses > 0);
    }

    void put(AbstractVillager trader) {
        if (data.isEmpty() || !(trader instanceof Villager villager)) {
            ((PastTraderAccess) trader).twoh$offers(offers.map(MerchantOffers::copy).orElse(null));
            return;
        }
        // The place knows the villager by its trade, so it is given up before that changes.
        villager.releasePoi(MemoryModuleType.JOB_SITE);
        villager.getBrain().eraseMemory(MemoryModuleType.JOB_SITE);
        villager.setVillagerData(data.get());
        villager.setOffers(offers.map(MerchantOffers::copy).orElse(null));
        villager.setVillagerXp(experience);
        ServerLevel level = (ServerLevel) villager.level();
        workplace.filter(place -> place.dimension().equals(level.dimension()) && level.isLoaded(place.pos()) && level.getPoiManager()
                .take(data.get().getProfession().heldJobSite(), (type, pos) -> pos.equals(place.pos()), place.pos(), 1).isPresent())
                .ifPresent(place -> villager.getBrain().setMemory(MemoryModuleType.JOB_SITE, place));
        villager.refreshBrain(level);
    }
}
