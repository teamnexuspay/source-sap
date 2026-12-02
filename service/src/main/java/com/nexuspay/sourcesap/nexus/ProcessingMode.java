package com.nexuspay.sourcesap.nexus;

import java.util.Locale;

public enum ProcessingMode {
    TEST,
    DEMO,
    MOCK,
    LIVE;

    public String wireValue() {
        return name().toLowerCase(Locale.ROOT);
    }
}
