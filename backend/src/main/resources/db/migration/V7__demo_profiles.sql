-- Step 4/5: two DEMO profiles, for demonstrating the app without real kits.
--
-- They are NOT drug tests. Their reference colours are the colours of the
-- demo samples printed on the same A4 sheet as the reference card
-- (docs/card/FDL-CARD-1-print.svg). Card and samples come out of the same
-- printer, so after the photo is calibrated against the card, a printed
-- sample matches its reference here.
--
-- "demo": true lets the UI label every result from them as DEMO.
-- "placeholder": false because these colours are exact for the printed sheet.
-- The read window is wide (0-60 min) so a demo doesn't need a timer; the
-- TIMING rule itself is still tested with the real profiles.
--
-- Colours must match cv-service/tools/make_card.py and tests/test_pipeline.py.

INSERT INTO test_profiles (profile_id, version, name, target, mode, phase, enabled, definition) VALUES

('DEMO-COLOUR', 1, 'DEMO colour test (printed swatches)', 'Demo only, no drug', 'COLOUR', 1, true,
 '{"demo": true, "placeholder": false,
   "read_window_s": {"min": 0, "max": 3600},
   "outcomes": [
     {"result": "POSITIVE", "class": "DEMO-PURPLE", "label": "purple demo swatch", "ref_hex": "#5B2A86"},
     {"result": "NEGATIVE", "label": "pale demo swatch", "ref_hex": "#EFE6C4"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "Printed demo sheet FDL-CARD-1-print.svg"}'),

('DEMO-STRIP', 1, 'DEMO 3-panel strip (printed)', 'Demo only, no drug', 'STRIP', 1, true,
 '{"demo": true, "placeholder": false,
   "read_window_s": {"min": 0, "max": 3600},
   "panels": ["THC", "MOR", "AMP"],
   "rules": {"no_control_line": "INVALID", "control_and_test": "NEGATIVE",
             "control_only": "POSITIVE",
             "faint_test_ratio": {"min": 0.05, "max": 0.10, "result": "INCONCLUSIVE"}},
   "source": "Printed demo sheet FDL-CARD-1-print.svg"}');
