package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.entity.base.dragon.ADragonBaseFlyingRideable;
import net.minecraftforge.network.simple.SimpleChannel;
import network.vonix.isleofberkperformance.internal.FlapSoundState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Sends the flap-state packet only when the computed boolean changes instead of every tick
 * for every client-side flying dragon. The server handler only stores the boolean. The cached
 * state starts at -1 so the first observed value is always sent; it is per entity instance.
 */
@Mixin(value = ADragonBaseFlyingRideable.class, remap = true)
public abstract class ADragonBaseFlyingRideableFlapPacketMixin {
    @Unique
    private byte vonix$lastFlapPacketState = -1;

    @Redirect(
            method = "tick()V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/network/simple/SimpleChannel;sendToServer(Ljava/lang/Object;)V"
            ),
            require = 1
    )
    private void vonix$sendFlapStateOnChange(SimpleChannel channel, Object message) {
        if (message instanceof FlapSoundState state) {
            byte next = (byte) (state.vonix$shouldPlayFlapSounds() ? 1 : 0);
            if (next == this.vonix$lastFlapPacketState) {
                return;
            }
            this.vonix$lastFlapPacketState = next;
        }
        channel.sendToServer(message);
    }
}
