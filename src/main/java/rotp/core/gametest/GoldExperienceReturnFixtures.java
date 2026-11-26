package rotp.core.gametest;

import rotp.core.core.JojoMod;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.fluids.capability.wrappers.FluidBucketWrapper;
import net.neoforged.neoforge.registries.RegisterEvent;

@EventBusSubscriber(modid = JojoMod.MOD_ID)
public final class GoldExperienceReturnFixtures {
    private static final ResourceLocation FLUID = JojoMod.resLoc("ge_return_test_tank");
    private static final ResourceLocation PROJECTILE = JojoMod.resLoc("ge_return_test_projectile");

    private GoldExperienceReturnFixtures() {}

    @SubscribeEvent
    public static void registerItems(RegisterEvent event) {
        if (enabled()) {
            event.register(Registries.ITEM, items -> {
                items.register(FLUID, new Item(new Item.Properties().stacksTo(1)));
                items.register(PROJECTILE, new TestProjectileItem());
            });
        }
    }

    @SubscribeEvent
    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        if (enabled()) {
            event.registerItem(Capabilities.FluidHandler.ITEM, (stack, context) -> new TestTank(stack), item(FLUID));
        }
    }

    static ItemStack fluidContainer() { return new ItemStack(item(FLUID)); }

    static ItemStack projectile() { return new ItemStack(item(PROJECTILE)); }

    private static boolean enabled() {
        return Boolean.getBoolean("neoforge.gameTestServer")
                && JojoMod.MOD_ID.equals(System.getProperty("neoforge.enabledGameTestNamespaces"));
    }

    private static Item item(ResourceLocation id) { return BuiltInRegistries.ITEM.get(id); }

    private static final class TestTank extends FluidBucketWrapper {
        TestTank(ItemStack stack) {
            super(stack);
        }

        @Override
        public FluidStack getFluid() {
            return container.is(item(FLUID)) ? new FluidStack(Fluids.WATER, FluidType.BUCKET_VOLUME) : FluidStack.EMPTY;
        }

        @Override
        protected void setFluid(FluidStack fluid) {
            container = Items.BOWL.getDefaultInstance();
        }

        @Override
        public boolean canFillFluidType(FluidStack fluid) {
            return false;
        }
    }

    private static final class TestProjectileItem extends Item implements ProjectileItem {
        TestProjectileItem() {
            super(new Item.Properties());
        }

        @Override
        public Projectile asProjectile(Level level, Position pos, ItemStack stack, Direction direction) {
            Snowball snowball = new Snowball(level, pos.x(), pos.y(), pos.z());
            snowball.setItem(stack);
            return snowball;
        }
    }
}
