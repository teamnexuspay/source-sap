package com.nexuspay.sourcesap.nexus;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ProcessingModeResolver {

    private final boolean mockDownstream;

    public ProcessingModeResolver(@Value("${source-sap.mock-downstream:true}") boolean mockDownstream) {
        this.mockDownstream = mockDownstream;
    }

    public ProcessingMode resolve(String testMode, String demoMode) {
        if (isTrue(testMode)) {
            return ProcessingMode.TEST;
        }
        if (isTrue(demoMode)) {
            return ProcessingMode.DEMO;
        }
        return mockDownstream ? ProcessingMode.MOCK : ProcessingMode.LIVE;
    }

    private static boolean isTrue(String value) {
        return "true".equalsIgnoreCase(value);
    }
}
