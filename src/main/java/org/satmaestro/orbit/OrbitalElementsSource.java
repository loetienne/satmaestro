package org.satmaestro.orbit;

import java.util.List;
import java.util.Optional;

/** Where orbital elements come from: SatNOGS DB by default, or CelesTrak when chosen explicitly. */
public interface OrbitalElementsSource {

    /** The satellites used when a request names none; each catalogue decides what that list is. */
    List<OmmElements> defaultSatellites();

    /** One satellite by NORAD catalogue number, or empty if the catalogue does not know it. */
    Optional<OmmElements> satellite(int noradId);
}
