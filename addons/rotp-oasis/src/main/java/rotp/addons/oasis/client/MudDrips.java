package rotp.addons.oasis.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.entity.OasisControllerEntity;
import rotp.addons.oasis.ground.SunkItem;
import rotp.core.client.ClientGlobals;

/** The mud that runs off whoever melts, flies off a guard that is struck, and drips from liquefied things that lie about or are held. */
@EventBusSubscriber(modid = OasisAddon.MOD_ID, value = Dist.CLIENT)
public final class MudDrips {
    private static final ResourceLocation PICTURES = ResourceLocation.withDefaultNamespace("textures/atlas/particles.png");
    private static final double SEEN_WITHIN_BLOCKS = 32;
    private static final int[] MUD = { 0x6A4C33, 0x7A5A3E, 0x5C422C };

    // Each tick, for each step of melting.
    private static final float DROPS = 0.24F;
    private static final float HAZE = 0.06F;
    /** In first person nothing of one's own runs down before one's eyes. */
    private static final double OWN_DROPS_BELOW_SHARE = 0.55;

    /** A blow is new when its ten ticks of red have just begun. */
    private static final int JUST_STRUCK_TICKS = 9;
    private static final int GUARD_DROPS = 9;
    private static final float THING_DROPS = 0.09F;
    private static final float HELD_DROPS = 0.12F;

    private MudDrips() {}

    @SubscribeEvent
    public static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity().level() instanceof ClientLevel level)) {
            return;
        }
        if (event.getEntity() instanceof OasisControllerEntity stand) {
            LivingEntity wearer = stand.getUser();
            if (wearer != null && ClientGlobals.canSeeStands && stand.isStandBlocking() && GuardMud.struck(stand, wearer) == JUST_STRUCK_TICKS
                    && isSeen(wearer.position())) {
                splash(level, wearer);
            }
        }
        else if (event.getEntity() instanceof LivingEntity body) {
            MobEffectInstance melting = body.getEffect(OasisAddon.MELTING);
            if (melting != null && body.isAlive() && !body.isInvisible() && isSeen(body.position())) {
                melt(level, body, melting.getAmplifier() + 1);
            }
            for (InteractionHand hand : InteractionHand.values()) {
                if (body.getItemInHand(hand).has(OasisAddon.LIQUEFIED) && body.isAlive() && !body.isInvisible() && !isOwnView(body)
                        && isSeen(body.position())) {
                    dripFrom(level, body, hand);
                }
            }
        }
        else if (event.getEntity() instanceof ItemEntity item && item.getItem().has(OasisAddon.LIQUEFIED) && SunkItem.find(item) == null
                && isSeen(item.position()) && level.random.nextFloat() < THING_DROPS) {
            int color = LiquefiedLook.someColor(item.getItem(), level.random);
            Vec3 at = item.position().add(Mth.randomBetween(level.random, -0.12F, 0.12F), 0.22, Mth.randomBetween(level.random, -0.12F, 0.12F));
            add(MudDrop.flying(level, at, Vec3.ZERO, color));
        }
    }

    private static void melt(ClientLevel level, LivingEntity body, int step) {
        RandomSource random = level.random;
        boolean own = isOwnView(body);
        for (int i = some(random, DROPS * step * wanted()); i > 0; i--) {
            double up = Mth.lerp(random.nextDouble(), 0.1, own ? OWN_DROPS_BELOW_SHARE : 0.95);
            add(MudDrop.on(level, body, beside(body, random, 0.45, up), mud(random)));
        }
        for (int i = own ? 0 : some(random, HAZE * step * wanted()); i > 0; i--) {
            add(new MudHaze(level, beside(body, random, 0.4, Mth.lerp(random.nextDouble(), 0.15, 1))));
        }
    }

    private static void dripFrom(ClientLevel level, LivingEntity body, InteractionHand hand) {
        RandomSource random = level.random;
        Vec3 ahead = Vec3.directionFromRotation(0, body.yBodyRot), right = new Vec3(-ahead.z, 0, ahead.x);
        boolean isRight = (hand == InteractionHand.MAIN_HAND) == (body.getMainArm() == HumanoidArm.RIGHT);
        Vec3 held = body.position().add(ahead.add(right.scale(isRight ? 1 : -1)).scale(body.getBbWidth() * 0.6)).add(0, body.getBbHeight() * 0.4, 0);
        for (int i = some(random, HELD_DROPS * wanted()); i > 0; i--) {
            Vec3 at = held.add(Mth.randomBetween(random, -0.1F, 0.1F), 0, Mth.randomBetween(random, -0.1F, 0.1F));
            add(MudDrop.flying(level, at, Vec3.ZERO, LiquefiedLook.someColor(body.getItemInHand(hand), random)));
        }
    }

    private static boolean isOwnView(LivingEntity body) {
        return body == Minecraft.getInstance().getCameraEntity() && Minecraft.getInstance().options.getCameraType().isFirstPerson();
    }

    private static Vec3 beside(LivingEntity body, RandomSource random, double shareOfWidth, double shareOfHeight) {
        double angle = random.nextDouble() * Math.PI * 2, out = body.getBbWidth() * shareOfWidth;
        return body.position().add(Math.cos(angle) * out, body.getBbHeight() * shareOfHeight, Math.sin(angle) * out);
    }

    private static void splash(ClientLevel level, LivingEntity wearer) {
        RandomSource random = level.random;
        Vec3 ahead = Vec3.directionFromRotation(0, wearer.yBodyRot), aside = new Vec3(-ahead.z, 0, ahead.x);
        for (int i = some(random, GUARD_DROPS * wanted()); i > 0; i--) {
            double side = Mth.randomBetween(random, -1, 1);
            Vec3 at = wearer.position().add(ahead.scale(0.45)).add(aside.scale(side * 0.35))
                    .add(0, wearer.getBbHeight() * Mth.randomBetween(random, 0.45F, 0.8F), 0);
            Vec3 speed = ahead.scale(Mth.randomBetween(random, 0.04F, 0.13F)).add(aside.scale(side * 0.09))
                    .add(0, Mth.randomBetween(random, 0.02F, 0.16F), 0);
            add(MudDrop.flying(level, at, speed, mud(random)));
        }
    }

    static int mud(RandomSource random) {
        return MUD[random.nextInt(MUD.length)];
    }

    private static int some(RandomSource random, float average) {
        return Mth.floor(average + random.nextFloat());
    }

    /** As the player has set it: all, fewer or few. */
    private static float wanted() {
        return switch (Minecraft.getInstance().options.particles().get()) {
            case ALL -> 1;
            case DECREASED -> 0.6F;
            case MINIMAL -> 0.3F;
        };
    }

    private static boolean isSeen(Vec3 at) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().closerThan(at, SEEN_WITHIN_BLOCKS);
    }

    private static void add(Particle particle) {
        Minecraft.getInstance().particleEngine.add(particle);
    }

    /** @param name of one of the game's own pictures in {@code textures/particle} */
    static TextureAtlasSprite picture(String name) {
        return ((TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(PICTURES)).getSprite(ResourceLocation.withDefaultNamespace(name));
    }
}
