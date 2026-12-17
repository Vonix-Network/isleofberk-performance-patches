package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.dragons.deadlynadder.DeadlyNadder;
import com.GACMD.isleofberk.entity.dragons.deadlynadder.DeadlyNadderWingLayer;
import net.minecraft.resources.ResourceLocation;
import network.vonix.isleofberkperformance.internal.RenderResourceCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Reuses the fixed Deadly Nadder wing-membrane resources selected by variant. */
@Mixin(value = DeadlyNadderWingLayer.class, remap = false)
public abstract class DeadlyNadderWingLayerResourceMixin {
    @Redirect(
            method = "getNadderEntityTexture(Lcom/GACMD/isleofberk/entity/dragons/deadlynadder/DeadlyNadder;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At(value = "NEW", target = "net/minecraft/resources/ResourceLocation"),
            require = 11,
            remap = false
    )
    private ResourceLocation vonix$cacheMembraneResource(String namespace, String path) {
        return RenderResourceCache.twoArg(namespace, path);
    }
}
