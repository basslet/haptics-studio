/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import io.github.basslet.hapticsstudio.R
import java.util.Locale
import kotlin.math.ln
import kotlin.math.roundToInt

/** The system's answers of `areEffectsSupported`; any other is "no". */
const val EFFECT_UNKNOWN = 0
const val EFFECT_YES = 1

/** The system gives frequencies from API 34 on, and envelopes from 36 on. */
private val RESONANCE_FROM = 14 to 34
private val ENVELOPES_FROM = 16 to 36

/** What the vibrator takes as an envelope; all 0 where it takes none. */
data class Envelopes(
    val supported: Boolean,
    val points: Int,
    val shortestMs: Long,
    val longestPointMs: Long,
    val longestMs: Long,
)

/** How strong the vibrator can be at each frequency, in Hz and g. */
data class Output(
    val minHz: Float,
    val maxHz: Float,
    val strongestG: Float,
    val curve: List<Pair<Int, Float>>,
)

/** Where [hz] stands from [from] to [to], 0 to 1, on a logarithmic axis. */
fun logPosition(hz: Int, from: Int, to: Int): Float {
  // There is no logarithm of 0 or less.
  val low = from.coerceAtLeast(1)
  val across = ln(to.coerceAtLeast(low + 1).toFloat() / low)
  return (ln(hz.coerceAtLeast(low).toFloat() / low) / across).coerceIn(0f, 1f)
}

data class Fact(val name: Int, val value: String)

/**
 * What the system says about this phone and its haptics, and nothing it does not say. A value is
 * `null` where the phone is too old to be asked, and `NaN` or empty where it gives none.
 */
data class PhoneReport(
    val model: String,
    val release: String,
    val sdk: Int,
    val isSaving: Boolean,
    val hasVibrator: Boolean,
    val hasStrengthControl: Boolean,
    val hasHapticSound: Boolean,
    val resonanceHz: Float?,
    val qFactor: Float?,
    val envelopes: Envelopes?,
    val output: Output?,
    val effects: List<Int>,
    val primitives: List<Boolean>,
) {
  fun phone(words: Words): List<Fact> =
      listOf(
          Fact(R.string.fact_model, model),
          Fact(R.string.fact_system, words.string(R.string.system_value, release, sdk)),
          Fact(R.string.fact_saver, words.string(if (isSaving) R.string.on else R.string.off)),
      )

  /** Without a vibrator only that, so that no row says otherwise. */
  fun haptics(words: Words): List<Fact> {
    fun yes(it: Boolean) = words.string(if (it) R.string.yes else R.string.no)
    val vibrator = Fact(R.string.fact_vibrator, yes(hasVibrator))
    if (!hasVibrator) return listOf(vibrator)
    return listOf(
        vibrator,
        Fact(R.string.fact_strength, yes(hasStrengthControl)),
        Fact(R.string.fact_audio, yes(hasHapticSound)),
        Fact(R.string.fact_resonance, resonance(words)),
        Fact(R.string.fact_q, q(words)),
    ) +
        envelopeFacts(words) +
        listOf(
            Fact(
                R.string.fact_strongest,
                output(words) {
                  words.string(R.string.acceleration, "%.1f".format(Locale.ENGLISH, it.strongestG))
                }),
            Fact(R.string.fact_effects, effectCount(words)),
            Fact(
                R.string.fact_primitives,
                words.string(R.string.count_of, primitives.count { it }, primitives.size)),
        )
  }

  /** What the drawing of the output shows and no row says: where it is strongest. */
  fun graph(words: Words): String? =
      output?.curve?.maxByOrNull { it.second }?.let { words.string(R.string.strongest_at, it.first) }

  /** The frequencies the vibrator plays, or why there are none to say; `null` without one. */
  fun range(words: Words): String? {
    if (!hasVibrator) return null
    return output(words) {
      words.string(R.string.hz_range, it.minHz.roundToInt(), it.maxHz.roundToInt())
    }
  }

  private fun needs(words: Words, from: Pair<Int, Int>) =
      words.string(R.string.needs_android, from.first)

  private fun resonance(words: Words): String {
    val hz = resonanceHz ?: return needs(words, RESONANCE_FROM)
    return if (hz.isNaN()) words.string(R.string.unknown)
    else words.string(R.string.hz, hz.roundToInt())
  }

  private fun q(words: Words): String {
    val q = qFactor ?: return needs(words, RESONANCE_FROM)
    return if (q.isNaN()) words.string(R.string.unknown) else "%.1f".format(Locale.ENGLISH, q)
  }

  private fun envelopeFacts(words: Words): List<Fact> {
    fun value(said: (Envelopes) -> String) = envelopes?.let(said) ?: needs(words, ENVELOPES_FROM)
    fun length(of: (Envelopes) -> Long) = value {
      val ms = of(it)
      if (ms > 0) words.string(R.string.ms, ms.toInt()) else words.string(R.string.unknown)
    }
    val supported =
        Fact(
            R.string.fact_envelopes,
            value {
              if (it.supported) words.plural(R.plurals.points, it.points)
              else words.string(R.string.no)
            })
    // A vibrator that takes none has no lengths to give.
    if (envelopes?.supported == false) return listOf(supported)
    return listOf(
        supported,
        Fact(R.string.fact_shortest, length { it.shortestMs }),
        Fact(R.string.fact_longest, length { it.longestPointMs }),
        Fact(R.string.fact_envelope, length { it.longestMs }),
    )
  }

  private fun output(words: Words, said: (Output) -> String): String =
      when {
        sdk < ENVELOPES_FROM.second -> needs(words, ENVELOPES_FROM)
        // The system gives no profile exactly where the vibrator has no frequency control.
        else -> output?.let(said) ?: words.string(R.string.no_frequency_control)
      }

  private fun effectCount(words: Words): String {
    val yes = effects.count { it == EFFECT_YES }
    val unknown = effects.count { it == EFFECT_UNKNOWN }
    return when (unknown) {
      0 -> words.string(R.string.count_of, yes, effects.size)
      effects.size -> words.string(R.string.unknown)
      else -> words.string(R.string.count_of_unknown, yes, effects.size, unknown)
    }
  }
}

/** The model as people know it: with its maker, once. */
fun modelName(manufacturer: String, model: String): String =
    if (model.startsWith(manufacturer, ignoreCase = true)) model
    else "${manufacturer.replaceFirstChar { it.titlecase(Locale.ENGLISH) }} $model"
