package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.eggs.entity.base.large.ADragonLargeEggBase;
import com.GACMD.isleofberk.entity.eggs.entity.base.large.ADragonLargeEggModel;
import net.minecraft.resources.ResourceLocation;
import network.vonix.isleofberkperformance.internal.RenderResourceCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Reuses the fixed large-egg geo path without cancelling Variant Loader's remaps. */
@Mixin(value = ADragonLargeEggModel.class, remap = false)
public abstract class ADragonLargeEggModelResourceMixin {
    @Redirect(method = "getModelLocation(Lcom/GACMD/isleofberk/entity/eggs/entity/base/large/ADragonLargeEggBase;)Lnet/minecraft/resources/ResourceLocation;", at = @At(value = "NEW", target = "net/minecraft/resources/ResourceLocation"), remap = false)
    private ResourceLocation vonix$cacheEggModel(String namespace, String path) {
        return RenderResourceCache.twoArg(namespace, path);
    }
}
