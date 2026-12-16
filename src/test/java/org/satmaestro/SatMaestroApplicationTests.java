package org.satmaestro;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** The whole application starts: properties bind, Orekit data loads, beans wire together. */
@SpringBootTest(properties = "satmaestro.orekit.data-path=${orekit.data:orekit-data}")
class SatMaestroApplicationTests {

    @Test
    void contextLoads() {
    }
}
