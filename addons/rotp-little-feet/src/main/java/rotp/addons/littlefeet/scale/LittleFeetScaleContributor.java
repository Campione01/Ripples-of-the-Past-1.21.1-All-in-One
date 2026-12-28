package rotp.addons.littlefeet.scale;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import rotp.addons.littlefeet.LittleFeetAddon;
import rotp.core.api.stand.StandScaleContributor;
import rotp.core.api.stand.StandUserSize;

public final class LittleFeetScaleContributor implements StandScaleContributor {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, LittleFeetAddon.MOD_ID);

    // The two sizes share one Pehkui factor. Keep their separate progress only while self-shrunk.
    // Tracking clients need the cut's share too, including when another Little Feet cut this user.
    record SelfShrink(float self, float target) {}

    static final DeferredHolder<AttachmentType<?>, AttachmentType<SelfShrink>> SELF_SHRINK =
            ATTACHMENTS.register("self_shrink", () -> AttachmentType.builder(() -> new SelfShrink(1, 1))
                    .sync(StreamCodec.composite(
                            ByteBufCodecs.FLOAT, SelfShrink::self,
                            ByteBufCodecs.FLOAT, SelfShrink::target, SelfShrink::new))
                    .build());

    public static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
        bus.addListener(LittleFeetScaleContributor::commonSetup);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> StandUserSize.registerContributor(new LittleFeetScaleContributor()));
    }

    @Override
    public void contribute(LivingEntity user, StandUserSize.Builder context) {
        SelfShrink shrink = user.getExistingDataOrNull(SELF_SHRINK);
        if (shrink == null) {
            return;
        }
        float actual = LittleFeetScaleTypes.scale().getScaleData(user).getScale();
        if (actual > 0 && actual < shrink.target()) {
            float selfFactor = actual / shrink.target();
            context.exemptStandShrink(selfFactor);
            context.exemptBodyHealthShrink(selfFactor);
        }
    }

    @Override
    public boolean stepScaleRecovery(LivingEntity user, float maxStep) {
        return LittleFeetScaleService.stepScaleRecovery(user, maxStep);
    }
}
