package network.vonix.isleofberkperformance.mixin;

import com.GACMD.isleofberk.particles.FireBoltParticle;
import com.GACMD.isleofberk.particles.FireCoatParticle;
import com.GACMD.isleofberk.particles.FlameParticle;
import com.GACMD.isleofberk.particles.FuryBoltParticle;
import com.GACMD.isleofberk.particles.GasParticle;
import com.GACMD.isleofberk.particles.SkrillLightningParticle;
import com.GACMD.isleofberk.particles.SkrillSkillParticle;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replaces the per-spawn {@code new Random()} used only to pick a visual rotation/flip with
 * the thread-local generator. Distribution is uniform and no shared state is created.
 */
@Mixin(
        value = {
                FireBoltParticle.class,
                FireCoatParticle.class,
                FlameParticle.class,
                FuryBoltParticle.class,
                GasParticle.class,
                SkrillLightningParticle.class,
                SkrillSkillParticle.class
        },
        remap = false
)
public abstract class IoBParticleRandomMixin {
    @Redirect(
            method = "<init>(Lnet/minecraft/client/multiplayer/ClientLevel;DDDDLnet/minecraft/client/particle/SpriteSet;)V",
            at = @At(value = "NEW", target = "java/util/Random"),
            require = 1,
            remap = false
    )
    private static Random vonix$sharedParticleRandom() {
        return ThreadLocalRandom.current();
    }
}
