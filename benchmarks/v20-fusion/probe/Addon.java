package smoke;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
@Mod("independent_terrain_probe")
public final class Addon {
    private static final String MOD = "independent_terrain_probe";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK,MOD);
    public static final java.util.function.Supplier<Block> EXTRA = BLOCKS.register("marker", () -> new Block(BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(MOD,"marker")))));
    public Addon() {
        BLOCKS.register(FMLJavaModLoadingContext.get().getModBusGroup());
        System.out.println("EXTERNAL_FORGE_MOD_LOADED " + FMLEnvironment.dist);
        if (FMLEnvironment.dist == Dist.CLIENT) ClientProbe.start();
    }
}
