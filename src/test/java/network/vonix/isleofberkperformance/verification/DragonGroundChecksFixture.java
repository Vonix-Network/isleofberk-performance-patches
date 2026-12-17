package network.vonix.isleofberkperformance.verification;

import network.vonix.isleofberkperformance.internal.DragonGroundChecks;

/** Exhaustive boolean equivalence check of the ground/air scan reductions. */
public final class DragonGroundChecksFixture {
    private DragonGroundChecksFixture() {}

    public static void main(String[] args) {
        int checks = 0;
        for (int mask = 0; mask < (1 << 4); mask++) {
            boolean b1 = (mask & 1) != 0;
            boolean b2 = (mask & 2) != 0;
            boolean b3 = (mask & 4) != 0;
            boolean b4 = (mask & 8) != 0;
            boolean upstreamAir = !b1 && !b2 && !b3 && !b4;
            require(DragonGroundChecks.airSpaceClear(b1, b2, b3, b4) == upstreamAir,
                    "airSpaceClear mismatch for " + mask);
            boolean upstreamFlying = !(!b1 && !b2 && !b3 && !b4);
            require(DragonGroundChecks.onGroundFlying(b1, b2, b3, b4) == upstreamFlying,
                    "onGroundFlying mismatch for " + mask);
            checks += 2;
        }
        for (int mask = 0; mask < (1 << 2); mask++) {
            boolean b1 = (mask & 1) != 0;
            boolean b2 = (mask & 2) != 0;
            boolean upstreamTerror = !(!b1 && !b2);
            require(DragonGroundChecks.onGroundTerribleTerror(b1, b2) == upstreamTerror,
                    "onGroundTerribleTerror mismatch for " + mask);
            checks++;
        }
        for (int mask = 0; mask < (1 << 7); mask++) {
            boolean s1 = (mask & 1) != 0;
            boolean s2 = (mask & 2) != 0;
            boolean s3 = (mask & 4) != 0;
            boolean l1 = (mask & 8) != 0;
            boolean l2 = (mask & 16) != 0;
            boolean l3 = (mask & 32) != 0;
            boolean groundDragon = (mask & 64) != 0;
            boolean upstreamAirborne = !s1
                    && !s2
                    && !s3
                    && (!s1 || s3)
                    && !l1
                    && !l2
                    && !l3
                    && (!l1 || l3 || !groundDragon);
            require(DragonGroundChecks.onGroundBase(s1, s2, s3, l1, l2, l3, groundDragon) == !upstreamAirborne,
                    "onGroundBase mismatch for " + mask);
            checks++;
        }
        System.out.println("DragonGroundChecksFixture: PASS (" + checks + " exhaustive boolean checks)");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
