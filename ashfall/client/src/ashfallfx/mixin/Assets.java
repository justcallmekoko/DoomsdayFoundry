package ashfallfx.mixin;

import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(ReloadableResourceManager.class)
abstract class Assets {
    @Shadow @Final private PackType type;
    @ModifyVariable(method="createReload",at=@At("HEAD"),argsOnly=true)
    private List<PackResources> resources(List<PackResources> packs){
        if(type!=PackType.CLIENT_RESOURCES||FabricLoader.getInstance().isModLoaded("fabric-resource-loader-v0"))return packs;
        var root=FabricLoader.getInstance().getModContainer("ashfallfx").orElseThrow().getRootPaths().getFirst();
        var list=new ArrayList<>(packs);
        list.add(new PathPackResources(new PackLocationInfo("ashfallfx",Component.literal("DoomsdayFoundry FX"),PackSource.BUILT_IN,Optional.empty()),root));
        return list;
    }
}
