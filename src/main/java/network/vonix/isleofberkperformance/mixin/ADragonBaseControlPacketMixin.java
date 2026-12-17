package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.base.dragon.ADragonBase;
import net.minecraft.world.entity.Entity;
import network.vonix.isleofberkperformance.internal.ClientPacketGates;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Stops unridden client-side dragons from sending four control packets every tick.
 *
 * <p>Every {@code ControlMessage*} server handler already ignores packets unless the sender's
 * vehicle is that dragon. The client gate tests {@code localPlayer.getVehicle() == this}, which
 * is a superset of the server predicates (ownership and vehicle-type checks still run server-side),
 * so every packet the server would accept is still sent.
 */
@Mixin(value = ADragonBase.class, remap = true)
public abstract class ADragonBaseControlPacketMixin {
    @Inject(method = "updateClientControls()V", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void vonix$gateUnriddenControlPackets(CallbackInfo ci) {
        if (!ClientPacketGates.isLocalPlayerVehicle((Entity) (Object) this)) {
            ci.cancel();
        }
    }
}
