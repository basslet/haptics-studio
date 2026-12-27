/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.basslet.hapticsstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.units.End
import io.github.basslet.hapticsstudio.units.Limits
import io.github.basslet.hapticsstudio.units.Method
import io.github.basslet.hapticsstudio.units.Phone
import io.github.basslet.hapticsstudio.units.Settings
import io.github.basslet.hapticsstudio.units.Simpler
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.Chip
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.SelectedMode
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.ui.theme.tabular
import kotlin.math.roundToInt

private val PHONE_NAMES =
    mapOf(
        null to R.string.phone_off,
        Phone.MID_RANGE to R.string.phone_mid_range,
        Phone.BUDGET to R.string.phone_budget,
        Phone.OLD to R.string.phone_old,
    )

private val METHOD_NAMES =
    mapOf(
        Method.ENVELOPE to R.string.method_envelope,
        Method.WAVEFORM to R.string.method_waveform,
        Method.ONOFF to R.string.method_onoff,
    )

/** Three simpler phones to pick from, each with its settings, beside the clip as designed. */
@Composable
fun SimplerPanel(model: PlayModel, modifier: Modifier, done: () -> Unit) {
  val selected = model.phones.selected
  Column(modifier.padding(12.dp)) {
    PanelHeader(stringResource(R.string.simpler_open), done = done)
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 4.dp),
        Arrangement.spacedBy(8.dp),
    ) {
      // Without envelopes Mid-range, which is one, takes nothing away.
      val hasEnvelopes = model.hasFrequency
      Segments(
          listOf(null) + Phone.entries,
          selected,
          { stringResource(PHONE_NAMES.getValue(it)) },
          { "phone.${it?.name ?: "OFF"}" },
          enabled = { hasEnvelopes || it != Phone.MID_RANGE },
      ) {
        model.pick(it)
      }
      if (!hasEnvelopes) Small(stringResource(R.string.mid_range_note))
      Buttons(model, selected)
      if (selected == null) {
        UsedMethod(model)
        Text(
            stringResource(R.string.simpler_help),
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = inter(17),
            color = TextColor)
      } else {
        SettingsCard(model, model.phones.settings(selected))
        Footer(model)
      }
    }
  }
}

/** How this phone plays the open clip as designed; `null` where nothing of it vibrates. */
internal fun PlayModel.methodOfOpenClip(): Method? {
  val open = clip?.takeIf { hasHaptics && it.shape.lengthMs > 0 } ?: return null
  // A debug build can say that the phone has no envelopes; the player asks the real motor.
  val envelope = hasFrequency && player.playsEnvelope(open.id)
  return if (envelope) Method.ENVELOPE else Method.WAVEFORM
}

@Composable
private fun Small(text: String, modifier: Modifier = Modifier) {
  Text(text, modifier.padding(horizontal = 16.dp), style = inter(15), color = DimText)
}

/** As designed and, when one is on, like the simpler phone. */
@Composable
private fun Buttons(model: PlayModel, selected: Phone?) {
  Row(Modifier.fillMaxWidth().background(Chip, RoundedCornerShape(16.dp)).padding(vertical = 8.dp)) {
    val sides = mutableListOf(Trigger.DESIGNED to R.string.as_designed)
    if (selected != null) sides.add(Trigger.SIMPLER to PHONE_NAMES.getValue(selected))
    for ((on, id) in sides) {
      val name = stringResource(id)
      Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(156.dp), Alignment.Center) {
          LiveRing(model, on, RingStyle.PANEL, Modifier.size(156.dp))
          PlayButton(
              model, on, 72.dp, "play.${on.name.lowercase()}", lengthLine(model, on), name)
        }
        Text(
            name,
            // The button says it.
            Modifier.clearAndSetSemantics {},
            style = inter(15, FontWeight.SemiBold),
            color = TextColor,
            textAlign = TextAlign.Center)
      }
    }
  }
}

/** Named like the methods of the simpler phones, so that they compare. */
@Composable
private fun UsedMethod(model: PlayModel) {
  val method = model.methodOfOpenClip() ?: return
  Column(Modifier.testTag("method.used").fillMaxWidth().background(Chip, RoundedCornerShape(14.dp))) {
    ValueRow(stringResource(R.string.method), stringResource(METHOD_NAMES.getValue(method)))
  }
}

/** A setting the method cannot do is fixed. */
@Composable
private fun SettingsCard(model: PlayModel, settings: Settings) {
  val limits = Limits(settings)
  val method = settings.method
  val onOff = method == Method.ONOFF
  Column(Modifier.fillMaxWidth().background(Chip, RoundedCornerShape(14.dp))) {
    Small(stringResource(R.string.method), Modifier.padding(top = 8.dp, bottom = 4.dp))
    Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
      Segments(
          Method.entries.filter { model.hasFrequency || it != Method.ENVELOPE },
          method,
          { stringResource(METHOD_NAMES.getValue(it!!)) },
          { "method.${it?.name}" },
          ground = Card,
      ) {
        model.change(settings.copy(method = it))
      }
    }
    Toggle("strength", R.string.fixed_strength, limits.fixedStrength, !onOff) {
      model.change(settings.copy(fixedStrength = it))
    }
    Toggle("frequency", R.string.fixed_frequency, limits.fixedFrequency, method == Method.ENVELOPE) {
      model.change(settings.copy(fixedFrequency = it))
    }
    Toggle("emphasis", R.string.emphasis_points, limits.emphasis, method != Method.ENVELOPE) {
      model.change(settings.copy(emphasis = it))
    }
    Range(model, settings, limits.fixedFrequency)
  }
}

@Composable
private fun Toggle(
    tag: String,
    label: Int,
    checked: Boolean,
    enabled: Boolean,
    change: (Boolean) -> Unit,
) {
  HorizontalDivider(color = Card)
  Row(
      Modifier.testTag(tag)
          .fillMaxWidth()
          .toggleable(checked, enabled, Role.Switch, change)
          .heightIn(min = 48.dp)
          .padding(horizontal = 16.dp),
      Arrangement.spacedBy(12.dp),
      Alignment.CenterVertically,
  ) {
    Text(
        stringResource(label),
        Modifier.weight(1f),
        style = inter(16),
        color = if (enabled) TextColor else DimText)
    Switch(
        checked,
        null,
        enabled = enabled,
        colors =
            SwitchDefaults.colors(
                checkedTrackColor = SelectedMode,
                disabledCheckedTrackColor = SelectedMode.copy(alpha = 0.5f),
                disabledCheckedThumbColor = DimText,
            ))
  }
}

/** The frequency range; `Simpler` keeps its ends apart. */
@Composable
private fun Range(model: PlayModel, settings: Settings, locked: Boolean) {
  val range = settings.range
  val name = stringResource(R.string.frequency_range)
  fun moved(to: ClosedFloatingPointRange<Float>): Settings {
    val low = to.start.roundToInt()
    val end = if (low != range.first) End.LOW else End.HIGH
    val at = if (end == End.LOW) low else to.endInclusive.roundToInt()
    return settings.copy(range = Simpler.range(range, end, at))
  }
  HorizontalDivider(color = Card)
  Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
      Text(name, style = inter(16), color = if (locked) DimText else TextColor)
      Text(
          if (locked) stringResource(R.string.range_none)
          else stringResource(R.string.range_percent, range.first, range.last),
          style = inter(16).tabular,
          color = DimText)
    }
    RangeSlider(
        value = range.first.toFloat()..range.last.toFloat(),
        onValueChange = { model.change(moved(it), applying = false) },
        onValueChangeFinished = model::apply,
        modifier =
            Modifier.testTag("range").semantics {
              contentDescription = name
              if (locked) disabled()
            },
        enabled = !locked,
        valueRange = 0f..100f)
  }
}

@Composable
private fun Footer(model: PlayModel) {
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Small(stringResource(R.string.sound_stays), Modifier.weight(1f))
    if (model.phones.isChanged) {
      Box(
          Modifier.testTag("reset")
              .clip(RoundedCornerShape(24.dp))
              .clickable(role = Role.Button, onClick = model::reset)
              .heightIn(min = 48.dp)
              .widthIn(min = 64.dp)
              .padding(horizontal = 8.dp),
          Alignment.Center,
      ) {
        Text(stringResource(R.string.reset), style = inter(15, FontWeight.SemiBold), color = TextColor)
      }
    }
  }
}
