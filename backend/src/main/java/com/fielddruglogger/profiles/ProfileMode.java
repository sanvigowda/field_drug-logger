package com.fielddruglogger.profiles;

/** How a kit is read. Matches the CHECK constraint on test_profiles.mode. */
public enum ProfileMode {
    /** Colour change compared against reference colours (Marquis, Mecke, ...). */
    COLOUR,
    /** Control and test lines on a cassette (urine multi-panel card). */
    STRIP,
    /** An instrument's screen, photographed, result typed in by hand. */
    INSTRUMENT
}
