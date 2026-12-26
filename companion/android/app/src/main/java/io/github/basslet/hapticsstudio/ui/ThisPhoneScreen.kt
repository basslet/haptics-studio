/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MobileOff
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.LowFrequency
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.inter

/** This phone: a test tap, what the system reports, and what it does not reveal. */
@Composable
fun ThisPhoneScreen(model: PlayModel, back: () -> Unit) {
  val report = report(model)
  val words = rememberWords()
  ScrollColumn(stringResource(R.string.this_phone)) {
    BackRow(stringResource(R.string.tab_settings), stringResource(R.string.this_phone), back)
    if (model.hasHaptics) TestTap(model)
    else NoteLine(stringResource(R.string.device_no_haptics), Icons.Outlined.MobileOff, limit = true)
    report.range(words)?.let { OutputCard(it, report.output, report.graph(words)) }
    RowGroup(stringResource(R.string.phone_group), report.phone(words).map(::row))
    RowGroup(stringResource(R.string.haptics_group), report.haptics(words).map(::row))
    Text(
        stringResource(R.string.not_revealed),
        Modifier.padding(horizontal = 16.dp),
        style = inter(15),
        color = DimText)
  }
}

private fun row(fact: Fact): @Composable () -> Unit = {
  ValueRow(stringResource(fact.name), fact.value)
}

/** Read again when Battery Saver is switched. */
@Composable
private fun report(model: PlayModel): PhoneReport {
  val context = LocalContext.current
  var changes by remember { mutableStateOf(0) }
  DisposableEffect(context) {
    val receiver =
        object : BroadcastReceiver() {
          override fun onReceive(context: Context, intent: Intent) {
            changes++
          }
        }
    val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    onDispose { context.unregisterReceiver(receiver) }
  }
  return remember(changes, model.hasHaptics) {
    model.madeUpReport ?: readReport(context, model.hasHaptics)
  }
}

@Composable
private fun TestTap(model: PlayModel) {
  val clip = model.clipOf(Trigger.LESSON) ?: return
  val card =
      Modifier.fillMaxWidth().background(Card, RoundedCornerShape(16.dp)).padding(18.dp)
  val button: @Composable () -> Unit = {
    PlayButton(
        model,
        Trigger.LESSON,
        92.dp,
        "tap",
        clipLine(clip),
        name = stringResource(R.string.test_tap),
        clipId = clip.id)
  }
  val text: @Composable (Modifier) -> Unit = {
    Column(it, Arrangement.spacedBy(4.dp)) {
      Text(stringResource(R.string.feel_this), style = inter(20, FontWeight.SemiBold), color = TextColor)
      Text(stringResource(R.string.check_settings), style = inter(15), color = DimText)
    }
  }
  if (largeText()) {
    Column(card, Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
      button()
      text(Modifier)
    }
  } else {
    Row(card, Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
      button()
      text(Modifier.weight(1f))
    }
  }
}

/** The frequencies the vibrator plays, and how strong at each. */
@Composable
private fun OutputCard(range: String, output: Output?, graph: String?) {
  Column(
      Modifier.fillMaxWidth().background(Card, RoundedCornerShape(16.dp)).padding(bottom = 8.dp),
  ) {
    ValueRow(stringResource(R.string.fact_output), range)
    if (output != null && output.curve.size > 1) {
      Canvas(
          Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(72.dp).clearAndSetSemantics {
            graph?.let { contentDescription = it }
          }) {
            val from = output.curve.first().first
            val across = (output.curve.last().first - from).coerceAtLeast(1)
            val most = output.curve.maxOf { it.second }.coerceAtLeast(0.001f)
            val points =
                output.curve.map { (hz, g) ->
                  Offset(size.width * (hz - from) / across, size.height * (1 - g / most))
                }
            val line = Path().apply { moveTo(points.first().x, points.first().y) }
            points.drop(1).forEach { line.lineTo(it.x, it.y) }
            val area =
                Path().apply {
                  addPath(line)
                  lineTo(size.width, size.height)
                  lineTo(0f, size.height)
                  close()
                }
            drawPath(area, LowFrequency.copy(alpha = 0.4f))
            drawPath(line, LowFrequency, style = Stroke(2.5.dp.toPx()))
          }
    }
  }
}
