package org.satmaestro.orbit;

import java.util.List;
import java.util.Optional;

/** Where orbital elements come from: CelesTrak today, a file or another catalogue later. */
public interface OrbitalElementsSource {

    /** All satellites of a named group, for example {@code amateur} or {@code stations}. */
    List<OmmElements> group(String group);

    /** One satellite by NORAD catalogue number, or empty if the catalogue does not know it. */
    Optional<OmmElements> satellite(int noradId);
}
