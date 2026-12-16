package org.satmaestro.orbit;

import java.io.File;
import java.nio.file.Path;

import org.orekit.data.DataContext;
import org.orekit.data.DataProvidersManager;
import org.orekit.data.DirectoryCrawler;
import org.orekit.data.ZipJarCrawler;
import org.orekit.frames.FramesFactory;
import org.orekit.time.TimeScalesFactory;
import org.orekit.utils.IERSConventions;

/**
 * Loads the Orekit reference data (leap seconds, Earth orientation parameters).
 *
 * <p>Orekit keeps this data in a global default context, so loading is done once per JVM.
 * The path can point to the {@code orekit-data} folder or to its zip archive.
 */
public final class OrekitData {

    private static Path loadedFrom;

    private OrekitData() {
    }

    /**
     * Registers the data folder or zip and checks right away that time scales and the
     * terrestrial frame can be built, so a missing or broken folder fails at startup.
     *
     * @throws IllegalStateException if the path does not exist or the data cannot be read
     */
    public static synchronized void load(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        if (loadedFrom != null) {
            if (!loadedFrom.equals(absolute)) {
                throw new IllegalStateException(
                        "Orekit data already loaded from " + loadedFrom + ", cannot switch to " + absolute);
            }
            return;
        }
        File file = absolute.toFile();
        if (!file.exists()) {
            throw new IllegalStateException("Orekit data not found at " + absolute
                    + ". Run ./scripts/fetch-orekit-data.sh or set satmaestro.orekit.data-path.");
        }
        DataProvidersManager manager = DataContext.getDefault().getDataProvidersManager();
        manager.addProvider(file.isDirectory() ? new DirectoryCrawler(file) : new ZipJarCrawler(file));
        try {
            TimeScalesFactory.getUTC();
            FramesFactory.getITRF(IERSConventions.IERS_2010, true);
        } catch (RuntimeException e) {
            manager.clearProviders();
            throw new IllegalStateException("Orekit data at " + absolute + " is incomplete: " + e.getMessage(), e);
        }
        loadedFrom = absolute;
    }
}
