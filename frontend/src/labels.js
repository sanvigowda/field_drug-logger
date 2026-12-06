// Words and colours for results, reasons and profile warnings, shared by screens.

export const RESULT_STYLE = {
  POSITIVE: 'result-positive',
  NEGATIVE: 'result-negative',
  INCONCLUSIVE: 'result-inconclusive',
  INVALID: 'result-invalid',
  PENDING: 'result-pending',
}

export const REASONS = {
  TIMING: 'The photo was taken outside the kit\'s read window, so the colour can\'t be trusted.',
  CALIBRATION: 'The reference card wasn\'t found or its colours didn\'t calibrate. Retake with the whole card visible, flat and evenly lit.',
  NO_CLEAR_MATCH: 'The colour doesn\'t clearly match any of the kit\'s reference colours.',
  INVALID_CONTROL: 'A control line is missing, so the strip is invalid. Use a new strip.',
  CV_UNAVAILABLE: 'The analysis service couldn\'t be reached. The test is saved; the result is added automatically when the service is back.',
}

export const MODE_LABELS = { COLOUR: 'Colour test', STRIP: 'Test strip', INSTRUMENT: 'Instrument' }

/** Warning tags for a profile: DEMO for the printed demo sheet, UNVERIFIED for textbook values. */
export function profileTags(profile) {
  if (!profile) return []
  const def = profile.definition ?? {}
  if (def.demo) return [{ text: 'DEMO', className: 'tag tag-demo', title: 'Demo profile for the printed sheet. Not a drug test.' }]
  if (profile.placeholder || !profile.verified) {
    return [{ text: 'UNVERIFIED', className: 'tag tag-unverified', title: 'Reference values not yet checked against real kits.' }]
  }
  return []
}
