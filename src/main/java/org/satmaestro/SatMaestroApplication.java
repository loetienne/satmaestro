package org.satmaestro;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SatMaestroApplication {

    public static void main(String[] args) {
        SpringApplication.run(SatMaestroApplication.class, args);
    }
}
