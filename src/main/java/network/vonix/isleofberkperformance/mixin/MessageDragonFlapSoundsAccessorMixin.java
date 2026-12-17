package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.network.message.MessageDragonFlapSounds;
import network.vonix.isleofberkperformance.internal.FlapSoundState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Read-only access to the flap-state flag for change detection in the send gate. */
@Mixin(value = MessageDragonFlapSounds.class, remap = false)
public abstract class MessageDragonFlapSoundsAccessorMixin implements FlapSoundState {
    @Accessor("shouldPlayFlapSounds")
    @Override
    public abstract boolean vonix$shouldPlayFlapSounds();
}
