package network.vonix.isleofberkperformance.internal;

/**
 * Exact boolean reductions of Isle of Berk 1.2.0's per-tick ground/air scan loops.
 *
 * <p>Every iteration of the upstream loops overwrites the same synced flag from its own
 * block lookups, so only the last iteration is observable. These helpers receive the
 * already-read block predicates for that last iteration and reproduce the upstream
 * branch result verbatim.
 */
public final class DragonGroundChecks {
    private DragonGroundChecks() {}

    /** Upstream {@code ADragonBase.airSpaceMechanics}: true when none of the four probes blocks motion. */
    public static boolean airSpaceClear(boolean blocksMotion1, boolean blocksMotion2, boolean blocksMotion3, boolean blocksMotion4) {
        return !blocksMotion1 && !blocksMotion2 && !blocksMotion3 && !blocksMotion4;
    }

    /** Upstream {@code ADragonBase.onGroundMechanics}: true when the dragon is on the ground. */
    public static boolean onGroundBase(
            boolean solid1,
            boolean solid2,
            boolean solid3,
            boolean liquid1,
            boolean liquid2,
            boolean liquid3,
            boolean groundDragon) {
        boolean airborne = !solid1
                && !solid2
                && !solid3
                && (!solid1 || solid3)
                && !liquid1
                && !liquid2
                && !liquid3
                && (!liquid1 || liquid3 || !groundDragon);
        return !airborne;
    }

    /** Upstream {@code ADragonBaseFlyingRideable.onGroundMechanics}: true when any probe blocks motion. */
    public static boolean onGroundFlying(boolean blocksMotion1, boolean blocksMotion2, boolean blocksMotion3, boolean blocksMotion4) {
        return !(!blocksMotion1 && !blocksMotion2 && !blocksMotion3 && !blocksMotion4);
    }

    /** Upstream {@code TerribleTerror.onGroundMechanics}: true when either probe blocks motion. */
    public static boolean onGroundTerribleTerror(boolean blocksMotion1, boolean blocksMotion2) {
        return !(!blocksMotion1 && !blocksMotion2);
    }
}
