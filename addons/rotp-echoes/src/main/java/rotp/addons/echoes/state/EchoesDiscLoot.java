package rotp.addons.echoes.state;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.echoes.RotpEchoes;

/** Loot tables can write the legacy component directly, skipping StandDiscItem.withStand. */
public final class EchoesDiscLoot extends LootModifier {
    private static final MapCodec<EchoesDiscLoot> CODEC =
            RecordCodecBuilder.mapCodec(i -> codecStart(i).apply(i, EchoesDiscLoot::new));

    private EchoesDiscLoot(LootItemCondition[] conditions) {
        super(conditions);
    }

    public static void register(IEventBus bus) {
        DeferredRegister<MapCodec<? extends IGlobalLootModifier>> codecs = DeferredRegister.create(
                NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, RotpEchoes.MOD_ID);
        codecs.register("echoes_disc", () -> CODEC);
        codecs.register(bus);
    }

    @Override
    public MapCodec<EchoesDiscLoot> codec() {
        return CODEC;
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        loot.forEach(EchoesDisc::convert);
        return loot;
    }
}
