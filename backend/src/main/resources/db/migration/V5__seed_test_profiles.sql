-- Seed: all 15 test profiles, version 1 (PROJECT_CONTEXT section 5).
--
-- !!! PLACEHOLDER DATA !!!
-- The ref_hex colours are typical textbook colours for each reagent
-- (NIJ-STD-0604.01 / UNODC colour-test bulletins), and the read windows are
-- placeholders. Every profile ships with verified = false. Before results mean
-- anything: photograph real kits, replace ref_hex with measured Lab values,
-- copy read times from the kit leaflets, and publish that as version 2.
--
-- enabled: phase 1 = true; phase 2 and deferred (phase 3) = false.
-- profile_hash is filled in by the trigger from V2.

INSERT INTO test_profiles (profile_id, version, name, target, mode, phase, enabled, definition) VALUES

-- ===== Phase 1 (enabled) ===============================================
('NDDK-CAN-FBB', 1, 'Fast Blue BB', 'Cannabis (ganja / charas)', 'COLOUR', 1, true,
 '{"placeholder": true, "reagent": "Fast Blue BB salt",
   "read_window_s": {"min": 10, "max": 120},
   "outcomes": [
     {"result": "POSITIVE", "class": "CANNABIS", "label": "deep red / red-purple", "ref_hex": "#8E1B3A"},
     {"result": "NEGATIVE", "label": "no change", "ref_hex": "#EFEBDD"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "UNODC ST/NAR/40; NIJ-STD-0604.01"}'),

('NDDK-OPI-MARQ', 1, 'Marquis', 'Opiates / amphetamines / MDMA', 'COLOUR', 1, true,
 '{"placeholder": true, "reagent": "Formaldehyde in conc. sulfuric acid",
   "read_window_s": {"min": 5, "max": 60},
   "outcomes": [
     {"result": "POSITIVE", "class": "OPIATE",      "label": "purple / violet",      "ref_hex": "#6A1B9A"},
     {"result": "POSITIVE", "class": "AMPHETAMINE", "label": "orange to brown",      "ref_hex": "#C1440E"},
     {"result": "POSITIVE", "class": "MDMA",        "label": "dark purple to black", "ref_hex": "#2B1B3D"},
     {"result": "NEGATIVE", "label": "no change", "ref_hex": "#F4F1E8"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "NIJ-STD-0604.01"}'),

('NDDK-HER-MECKE', 1, 'Mecke', 'Heroin / "brown sugar"', 'COLOUR', 1, true,
 '{"placeholder": true, "reagent": "Selenious acid in conc. sulfuric acid",
   "read_window_s": {"min": 5, "max": 60},
   "outcomes": [
     {"result": "POSITIVE", "class": "OPIATE", "label": "blue-green to deep green", "ref_hex": "#2E7D5B"},
     {"result": "NEGATIVE", "label": "no change (pale yellow)", "ref_hex": "#F2EFD9"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "NIJ-STD-0604.01"}'),

('NDDK-METH-SIMON', 1, 'Simon''s', 'Methamphetamine', 'COLOUR', 1, true,
 '{"placeholder": true, "reagent": "Sodium nitroprusside + acetaldehyde, then sodium carbonate",
   "read_window_s": {"min": 10, "max": 90},
   "outcomes": [
     {"result": "POSITIVE", "class": "METHAMPHETAMINE", "label": "deep blue", "ref_hex": "#1F3A93"},
     {"result": "NEGATIVE", "label": "no blue (pale / pinkish)", "ref_hex": "#EDE2C8"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "NIJ-STD-0604.01"}'),

('NDDK-COC-COSCN', 1, 'Cobalt thiocyanate', 'Cocaine', 'COLOUR', 1, true,
 '{"placeholder": true, "reagent": "Cobalt(II) thiocyanate",
   "read_window_s": {"min": 5, "max": 60},
   "outcomes": [
     {"result": "POSITIVE", "class": "COCAINE", "label": "blue (flaky precipitate)", "ref_hex": "#1565C0"},
     {"result": "NEGATIVE", "label": "no change (pink)", "ref_hex": "#E8A0B4"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "NIJ-STD-0604.01; UNODC ST/NAR/40"}'),

('UDS-MULTI', 1, 'Urine multi-panel card', 'Multiple drugs (urine)', 'STRIP', 1, true,
 '{"placeholder": true,
   "read_window_s": {"min": 300, "max": 600},
   "panels": ["THC", "MOR", "AMP", "MET", "COC", "BZO"],
   "rules": {"no_control_line": "INVALID", "control_and_test": "NEGATIVE",
             "control_only": "POSITIVE", "faint_test_ratio": {"min": 0.05, "max": 0.10, "result": "INCONCLUSIVE"}},
   "source": "FDA 510(k) K232228 / K142800 (typical cassette layout)"}'),

-- ===== Phase 2 (stored, enabled later) =================================
('KDK-KET', 1, 'Ketamine test', 'Ketamine', 'COLOUR', 2, false,
 '{"placeholder": true, "reagent": "Cobalt(II) thiocyanate (ketamine variant)",
   "read_window_s": {"min": 5, "max": 60},
   "outcomes": [
     {"result": "POSITIVE", "class": "KETAMINE", "label": "blue", "ref_hex": "#1E5AA8"},
     {"result": "NEGATIVE", "label": "no change (pink)", "ref_hex": "#E8A0B4"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "UNODC colour-test manual"}'),

('NDDK-CAN-DL', 1, 'Duquenois-Levine', 'Cannabis (confirmatory)', 'COLOUR', 2, false,
 '{"placeholder": true, "reagent": "Vanillin + acetaldehyde in ethanol, HCl, then chloroform",
   "read_window_s": {"min": 30, "max": 180},
   "read_layer": "lower (chloroform)",
   "outcomes": [
     {"result": "POSITIVE", "class": "CANNABIS", "label": "purple in lower layer", "ref_hex": "#6B2D8C"},
     {"result": "NEGATIVE", "label": "colourless lower layer", "ref_hex": "#F1EFEA"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "NIJ-STD-0604.01; UNODC ST/NAR/40"}'),

('NDDK-OPM-FE', 1, 'Ferric chloride', 'Opium (meconic acid)', 'COLOUR', 2, false,
 '{"placeholder": true, "reagent": "Ferric chloride",
   "read_window_s": {"min": 5, "max": 60},
   "outcomes": [
     {"result": "POSITIVE", "class": "OPIUM", "label": "red / red-brown", "ref_hex": "#B23A2E"},
     {"result": "NEGATIVE", "label": "no change (yellow)", "ref_hex": "#E3B341"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "UNODC colour-test manual"}'),

('NDDK-BARB-DK', 1, 'Dille-Koppanyi', 'Barbiturates', 'COLOUR', 2, false,
 '{"placeholder": true, "reagent": "Cobalt acetate + isopropylamine in methanol",
   "read_window_s": {"min": 5, "max": 60},
   "outcomes": [
     {"result": "POSITIVE", "class": "BARBITURATE", "label": "red-violet", "ref_hex": "#7B3FA0"},
     {"result": "NEGATIVE", "label": "no change", "ref_hex": "#E6E0EE"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "NIJ-STD-0604.01"}'),

('PCDK-EPH-CHEN', 1, 'Chen''s test', 'Ephedrine / pseudoephedrine (precursor)', 'COLOUR', 2, false,
 '{"placeholder": true, "reagent": "Acetic acid, copper(II) sulfate, sodium hydroxide",
   "read_window_s": {"min": 10, "max": 90},
   "outcomes": [
     {"result": "POSITIVE", "class": "EPHEDRINE", "label": "violet / purple", "ref_hex": "#6D3C8E"},
     {"result": "NEGATIVE", "label": "no change (light blue)", "ref_hex": "#8FB8DE"}],
   "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
   "source": "NIJ-STD-0604.01"}'),

-- ===== Deferred (phase 3, stored, disabled) ============================
('NDDK-LSD-EHR', 1, 'Ehrlich', 'LSD', 'COLOUR', 3, false,
 '{"placeholder": true, "unverified_source": true,
   "reagent": "p-Dimethylaminobenzaldehyde in acid",
   "read_window_s": null,
   "outcomes": [],
   "note": "Colour data not verified from a primary source; fill in from the kit leaflet."}'),

('PCDK-AA-HYDROX', 1, 'Hydroxamic acid', 'Acetic anhydride (precursor)', 'COLOUR', 3, false,
 '{"placeholder": true, "unverified_source": true,
   "reagent": "Hydroxylamine, then ferric chloride",
   "read_window_s": null,
   "outcomes": [],
   "note": "Colour data not verified from a primary source; fill in from the kit leaflet."}'),

('OFT-SOTOXA', 1, 'Abbott SoToxa (oral fluid)', 'Multiple drugs (oral fluid)', 'INSTRUMENT', 3, false,
 '{"placeholder": true, "input": "photo of instrument screen + manually entered result",
   "fields": ["panel", "result"],
   "source": "Abbott SoToxa product page; FDA 510(k) K243365"}'),

('RAMAN-HANDHELD', 1, 'Handheld Raman', 'Substance identification', 'INSTRUMENT', 3, false,
 '{"placeholder": true, "input": "photo of instrument screen + manually entered result",
   "fields": ["library_match", "hit_quality_index", "result"],
   "source": "Instrument manufacturer documentation"}');
