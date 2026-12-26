/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.Chip
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.DisabledText
import io.github.basslet.hapticsstudio.ui.theme.LabelOnSelected
import io.github.basslet.hapticsstudio.ui.theme.Limit
import io.github.basslet.hapticsstudio.ui.theme.SelectedMode
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Phone

/** From this text size on, icons make room for the words. */
@Composable fun largeText() = LocalDensity.current.fontScale >= 1.5f

/**
 * What a keyboard reaches and presses: a ring shows where the focus is, and [press] takes the keys
 * it wants, once each time they go down.
 */
@Composable
fun Modifier.keys(press: (Key) -> Boolean): Modifier {
  var focused by remember { mutableStateOf(false) }
  val taken = remember { mutableSetOf<Key>() }
  return onFocusChanged { focused = it.isFocused }
      .onKeyEvent {
        when {
          it.type == KeyEventType.KeyUp -> taken.remove(it.key)
          it.nativeKeyEvent.repeatCount > 0 -> it.key in taken
          else -> press(it.key).also { wanted -> if (wanted) taken.add(it.key) }
        }
      }
      .focusable()
      .then(if (focused) Modifier.border(3.dp, SelectedMode, CircleShape) else Modifier)
}

/** One of a few, side by side or, where the text is large, in two rows or in one column. */
@Composable
fun <T> Segments(
    options: List<T>,
    selected: T,
    name: @Composable (T) -> String,
    tag: (T) -> String,
    enabled: (T) -> Boolean = { true },
    ground: Color = Chip,
    pick: (T) -> Unit,
) {
  Layout(
      content = {
        for (option in options) {
          val on = option == selected
          Box(
              Modifier.testTag(tag(option))
                  .clip(RoundedCornerShape(24.dp))
                  .selectable(on, enabled(option), Role.Tab) { pick(option) }
                  .background(if (on) SelectedMode else Color.Transparent)
                  .heightIn(min = 48.dp)
                  .padding(horizontal = 8.dp),
              Alignment.Center,
          ) {
            Text(
                name(option),
                style = inter(14, FontWeight.SemiBold),
                color =
                    when {
                      on -> LabelOnSelected
                      enabled(option) -> TextColor
                      else -> DisabledText
                    },
                softWrap = false)
          }
        }
      },
      modifier = Modifier.fillMaxWidth().background(ground, RoundedCornerShape(28.dp)).padding(4.dp),
  ) { parts, constraints ->
    val widest = parts.maxOf { it.maxIntrinsicWidth(constraints.maxHeight) }
    val across =
        listOf(parts.size, 2, 1).first { it == 1 || widest * it <= constraints.maxWidth }
    val cell = constraints.maxWidth / across
    val height = parts.maxOf { it.maxIntrinsicHeight(cell) }
    val placed = parts.map { it.measure(Constraints.fixed(cell, height)) }
    layout(constraints.maxWidth, height * ((parts.size + across - 1) / across)) {
      placed.forEachIndexed { i, part -> part.place(i % across * cell, i / across * height) }
    }
  }
}

private val MODE_NAMES =
    mapOf(
        Mode.ONESHOT to R.string.mode_oneshot,
        Mode.HOLD to R.string.mode_hold,
        Mode.LOOP to R.string.mode_loop,
        Mode.SCROLL to R.string.mode_scroll,
    )

@Composable
fun ModePicker(model: PlayModel) {
  Segments(
      Mode.entries,
      model.mode,
      { stringResource(MODE_NAMES.getValue(it)) },
      { "mode.${it.name}" },
  ) {
    model.mode = it
  }
}

/** The way into the simulation, which also says when one is on. */
@Composable
fun SimplerButton(model: PlayModel) {
  val large = largeText()
  val selected = model.phones.selected
  val label =
      when (selected) {
        Phone.MID_RANGE -> R.string.like_mid_range
        Phone.BUDGET -> R.string.like_budget
        Phone.OLD -> R.string.like_old
        null -> if (large) R.string.simpler_open_short else R.string.simpler_open
      }
  val colour = if (selected == null) TextColor else Limit
  Row(
      Modifier.testTag("simpler")
          .clip(RoundedCornerShape(24.dp))
          .clickable(role = Role.Button) { model.panel = Panel.SIMPLER }
          .background(Card)
          .heightIn(min = 48.dp)
          .padding(horizontal = 18.dp, vertical = 4.dp),
      Arrangement.spacedBy(8.dp),
      Alignment.CenterVertically,
  ) {
    if (!large) Icon(Icons.Outlined.Smartphone, null, Modifier.size(20.dp), colour)
    Text(
        stringResource(label),
        Modifier.weight(1f, fill = false),
        style = inter(15, FontWeight.SemiBold),
        color = colour,
        textAlign = TextAlign.Center)
    if (!large) {
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), colour)
    }
  }
}

/** The title of a panel and its way out. */
@Composable
fun PanelHeader(
    title: String,
    subtitle: String? = null,
    focus: FocusRequester? = null,
    done: () -> Unit,
) {
  Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Text(title, Modifier.semantics { heading() }, style = inter(20, FontWeight.SemiBold), color = TextColor)
      if (subtitle != null) Text(subtitle, style = inter(14), color = DimText)
    }
    Box(
        Modifier.testTag("done")
            .then(if (focus == null) Modifier else Modifier.focusRequester(focus))
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = done)
            .heightIn(min = 48.dp)
            .widthIn(min = 64.dp)
            .padding(horizontal = 8.dp),
        Alignment.Center,
    ) {
      Text(stringResource(R.string.done), style = inter(17, FontWeight.SemiBold), color = TextColor)
    }
  }
}
