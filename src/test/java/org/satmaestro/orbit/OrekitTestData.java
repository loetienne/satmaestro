package org.satmaestro.orbit;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Loads the Orekit data for tests, from -Dorekit.data, then $OREKIT_DATA, then ./orekit-data. */
public final class OrekitTestData {

    /** ISS two-line elements published on Wikipedia, epoch 2008-09-20 12:25:40 UTC. */
    public static final String ISS_LINE_1 = "1 25544U 98067A   08264.51782528 -.00002182  00000-0 -11606-4 0  2927";

    public static final String ISS_LINE_2 = "2 25544  51.6416 247.4627 0006703 130.5360 325.0288 15.72125391563537";

    /** When the test elements are supposed to have been downloaded: as soon as published, at their epoch. */
    public static final Instant RETRIEVED_AT = Instant.parse("2008-09-20T12:25:40Z");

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
            56353,
            "CelesTrak",
            RETRIEVED_AT);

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

    /** The 2008 ISS elements as if they had been measured at another time. */
    public static OmmElements issWithEpoch(String epoch) {
        return new OmmElements(
                ISS_OMM.noradId(),
                ISS_OMM.name(),
                ISS_OMM.objectId(),
                epoch,
                ISS_OMM.meanMotionRevPerDay(),
                ISS_OMM.eccentricity(),
                ISS_OMM.inclinationDeg(),
                ISS_OMM.raanDeg(),
                ISS_OMM.argPerigeeDeg(),
                ISS_OMM.meanAnomalyDeg(),
                ISS_OMM.bstar(),
                ISS_OMM.meanMotionDot(),
                ISS_OMM.meanMotionDdot(),
                ISS_OMM.classification(),
                ISS_OMM.ephemerisType(),
                ISS_OMM.elementSetNo(),
                ISS_OMM.revAtEpoch(),
                ISS_OMM.source(),
                ISS_OMM.retrievedAt());
    }

    /**
     * Real elements that SGP4 could not extrapolate to 2026-12-17, as downloaded from SatNOGS DB that
     * day: AENEAS (38760, elements of 2023) and SKYKRAFT-1 (55041, about to re-enter).
     */
    public static OmmElements brokenOrbit(int noradId) {
        try (InputStream json = OrekitTestData.class.getResourceAsStream("/satnogs-db/broken-orbits.json")) {
            for (JsonNode entry : new JsonMapper().readTree(json)) {
                if (entry.get("norad_cat_id").asInt() == noradId) {
                    return TleLines.parse(
                            noradId,
                            entry.get("tle0").asString(),
                            entry.get("tle1").asString(),
                            entry.get("tle2").asString(),
                            entry.get("tle_source").asString(),
                            Instant.parse("2026-12-17T22:51:02Z"));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        throw new IllegalArgumentException("not in the fixture: " + noradId);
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
                1,
                "test",
                RETRIEVED_AT);
    }
}
