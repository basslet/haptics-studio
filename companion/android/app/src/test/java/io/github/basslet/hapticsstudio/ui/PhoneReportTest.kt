/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The words of This phone for what a system reports, and for what it does not. */
class PhoneReportTest {
  private val full =
      PhoneReport(
          model = "Google Pixel 8",
          release = "16",
          sdk = 36,
          isSaving = false,
          hasVibrator = true,
          hasStrengthControl = true,
          hasHapticSound = false,
          resonanceHz = 150.4f,
          qFactor = 12.34f,
          envelopes = Envelopes(true, 16, 20, 1000, 16000),
          output = Output(60f, 300f, 1.23f, listOf(60 to 0.2f, 150 to 1.23f, 300 to 0.3f)),
          effects = listOf(EFFECT_YES, EFFECT_YES, EFFECT_YES, EFFECT_YES),
          primitives = listOf(true, true, false, true, true, true, true, true),
      )

  private fun values(report: PhoneReport) =
      report.haptics(TextCases).associate { it.name to it.value }

  @Test
  fun everyValueIsSaidInPlainWords() {
    assertEquals(
        listOf("Google Pixel 8", "Android 16, API 36", "Off"),
        full.phone(TextCases).map { it.value })
    assertEquals(
        listOf(
            R.string.fact_vibrator to "Yes",
            R.string.fact_strength to "Yes",
            R.string.fact_audio to "No",
            R.string.fact_resonance to "150 Hz",
            R.string.fact_q to "12.3",
            R.string.fact_envelopes to "Yes, 16 points",
            R.string.fact_shortest to "20 ms",
            R.string.fact_longest to "1000 ms",
            R.string.fact_envelope to "16000 ms",
            R.string.fact_strongest to "1.2 g",
            R.string.fact_effects to "4 of 4",
            R.string.fact_primitives to "7 of 8",
        ),
        full.haptics(TextCases).map { it.name to it.value })
    assertEquals("60 to 300 Hz", full.range(TextCases))
  }

  @Test
  fun whatThePhoneDoesNotGiveIsUnknown() {
    val none =
        full.copy(
            resonanceHz = Float.NaN,
            qFactor = Float.NaN,
            envelopes = Envelopes(false, 0, 0, 0, 0),
            output = null,
            effects = listOf(EFFECT_UNKNOWN, EFFECT_UNKNOWN, EFFECT_UNKNOWN, EFFECT_UNKNOWN))
    val said = values(none)
    for (name in listOf(R.string.fact_resonance, R.string.fact_q, R.string.fact_effects)) {
      assertEquals("Unknown", said[name])
    }
    val some = full.copy(effects = listOf(EFFECT_YES, 2, EFFECT_UNKNOWN, EFFECT_YES))
    assertEquals("2 of 4 (unknown: 1)", values(some)[R.string.fact_effects])
  }

  /** There Android's answer is "no", not "unknown". */
  @Test
  fun aVibratorWithoutEnvelopesOrFrequencyControlIsSaidToHaveNone() {
    val without = full.copy(envelopes = Envelopes(false, 0, 0, 0, 0), output = null)
    val said = values(without)
    assertEquals("No", said[R.string.fact_envelopes])
    for (name in listOf(R.string.fact_shortest, R.string.fact_longest, R.string.fact_envelope)) {
      assertNull(said[name])
    }
    assertEquals("No frequency control", said[R.string.fact_strongest])
    assertEquals("No frequency control", without.range(TextCases))
    assertNull(without.graph(TextCases))
  }

  @Test
  fun theGraphSaysWhereTheOutputIsStrongest() {
    assertEquals("Strongest at 150 Hz", full.graph(TextCases))
  }

  @Test
  fun anOlderPhoneIsToldTheVersionAValueNeeds() {
    val older =
        full.copy(
            release = "12", sdk = 31, resonanceHz = null, qFactor = null, envelopes = null,
            output = null)
    val said = values(older)
    assertEquals("Needs Android 14", said[R.string.fact_resonance])
    assertEquals("Needs Android 14", said[R.string.fact_q])
    for (name in
        listOf(
            R.string.fact_envelopes,
            R.string.fact_shortest,
            R.string.fact_longest,
            R.string.fact_envelope,
            R.string.fact_strongest)) {
      assertEquals("Needs Android 16", said[name])
    }
    assertEquals("Needs Android 16", older.range(TextCases))
  }

  @Test
  fun aDeviceWithoutHapticsShowsNoRowThatSaysOtherwise() {
    val without = full.copy(hasVibrator = false)
    assertEquals(listOf(R.string.fact_vibrator to "No"), without.haptics(TextCases).map { it.name to it.value })
    assertNull(without.range(TextCases))
  }

  @Test
  fun theModelNamesItsMakerOnce() {
    assertEquals("Google Pixel 8", modelName("Google", "Pixel 8"))
    assertEquals("OnePlus 12", modelName("OnePlus", "OnePlus 12"))
    assertEquals("Samsung SM-S921B", modelName("samsung", "SM-S921B"))
  }

  @Test
  fun theFrequenciesStandOnALogarithmicAxis() {
    assertEquals(0f, logPosition(50, 50, 800), 0f)
    assertEquals(0.25f, logPosition(100, 50, 800), 1e-6f)
    assertEquals(0.5f, logPosition(200, 50, 800), 1e-6f)
    assertEquals(1f, logPosition(800, 50, 800), 0f)
    // A lowest frequency of 0 or less counts as 1, and a range of one frequency is no range.
    assertEquals(0f, logPosition(0, 0, 100), 0f)
    assertEquals(0.5f, logPosition(10, -5, 100), 1e-6f)
    assertEquals(0f, logPosition(100, 100, 100), 0f)
  }
}
