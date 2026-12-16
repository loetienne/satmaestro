package org.satmaestro.orbit;

import java.nio.file.Path;

/** Loads the Orekit data for tests, from -Dorekit.data, then $OREKIT_DATA, then ./orekit-data. */
public final class OrekitTestData {

    /** ISS two-line elements published on Wikipedia, epoch 2008-09-20 12:25:40 UTC. */
    public static final String ISS_LINE_1 = "1 25544U 98067A   08264.51782528 -.00002182  00000-0 -11606-4 0  2927";

    public static final String ISS_LINE_2 = "2 25544  51.6416 247.4627 0006703 130.5360 325.0288 15.72125391563537";

    /** The same element set in OMM form, as CelesTrak would publish it. */
    public static final OmmElements ISS_OMM = new OmmElements(
            25544,
            "ISS (ZARYA)",
            "1998-067A",
            "2008-09-20T12:25:40.104192",
            15.72125391,
            0.0006703,
            51.6416,
            247.4627,
            130.5360,
            325.0288,
            -0.11606e-4,
            -0.00002182,
            0.0,
            'U',
            0,
            292,
            56353);

    private OrekitTestData() {}

    public static void ensureLoaded() {
        String configured = System.getProperty("orekit.data");
        if (configured == null || configured.isBlank()) {
            configured = System.getenv("OREKIT_DATA");
        }
        if (configured == null || configured.isBlank()) {
            configured = "orekit-data";
        }
        OrekitData.load(Path.of(configured));
    }

    /** Made-up elements at the same epoch as the ISS ones, to try other kinds of orbit. */
    public static OmmElements orbit(
            int noradId,
            String name,
            double meanMotionRevPerDay,
            double eccentricity,
            double inclinationDeg,
            double raanDeg,
            double argPerigeeDeg,
            double meanAnomalyDeg) {
        return new OmmElements(
                noradId,
                name,
                "",
                ISS_OMM.epoch(),
                meanMotionRevPerDay,
                eccentricity,
                inclinationDeg,
                raanDeg,
                argPerigeeDeg,
                meanAnomalyDeg,
                1.0e-4,
                0.0,
                0.0,
                'U',
                0,
                999,
                1);
    }
}
