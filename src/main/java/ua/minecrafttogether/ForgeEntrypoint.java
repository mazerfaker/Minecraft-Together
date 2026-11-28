package ua.minecrafttogether;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.api.distmarker.Dist;
@Mod("minecraft_together")
public final class ForgeEntrypoint {
    public ForgeEntrypoint(){
        if(FMLEnvironment.dist==Dist.CLIENT)new TogetherClient().onInitializeClient();
    }
}
