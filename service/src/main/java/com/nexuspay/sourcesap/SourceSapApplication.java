package com.nexuspay.sourcesap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Source SAP: NexusPay participant service. See the repository README for its role and flows. */
@SpringBootApplication
public class SourceSapApplication {

    public static void main(String[] args) {
        SpringApplication.run(SourceSapApplication.class, args);
    }
}
