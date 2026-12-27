/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.ui.theme.Background
import io.github.basslet.hapticsstudio.ui.theme.BodyText
import io.github.basslet.hapticsstudio.ui.theme.Chip
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.DisabledText
import io.github.basslet.hapticsstudio.ui.theme.LabelOnSelected
import io.github.basslet.hapticsstudio.ui.theme.Limit
import io.github.basslet.hapticsstudio.ui.theme.LowFrequency
import io.github.basslet.hapticsstudio.ui.theme.NoFrequency
import io.github.basslet.hapticsstudio.ui.theme.TextColor
import io.github.basslet.hapticsstudio.ui.theme.ParagraphText
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter
import io.github.basslet.hapticsstudio.ui.theme.tabular

/**
 * A full screen: what there is to read, and what there is to press at its end. Where the text is
 * too large for the screen it scrolls as a whole.
 */
@Composable
fun Page(
    buttons: @Composable ColumnScope.() -> Unit = {},
    /** Names the screen to a screen reader, which says it when the screen arrives. */
    pane: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
  val title = pane?.let { stringResource(it) }
  BoxWithConstraints(
      Modifier.fillMaxSize()
          .background(Background)
          .statusBarsPadding()
          .navigationBarsPadding()
          .imePadding()
          .then(if (title == null) Modifier else Modifier.semantics { paneTitle = title }),
      Alignment.TopCenter,
  ) {
    val height = maxHeight
    Column(
        Modifier.verticalScroll(rememberScrollState())
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .heightIn(min = height)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        Arrangement.spacedBy(18.dp),
    ) {
      content()
      Spacer(Modifier.weight(1f))
      Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = buttons)
    }
  }
}

@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier, size: Int = 32, line: Int = 36) {
  Text(
      text,
      modifier.semantics { heading() },
      style = inter(size, FontWeight.SemiBold, line.toDouble(), -0.4),
      color = Touch)
}

@Composable
fun Paragraph(text: String, modifier: Modifier = Modifier, style: TextStyle = ParagraphText) {
  Text(text, modifier, style = style, color = BodyText)
}

@Composable
fun BigButton(
    title: String,
    tag: String,
    primary: Boolean = true,
    enabled: Boolean = true,
    ground: Color = Chip,
    icon: ImageVector? = null,
    action: () -> Unit,
) {
  Row(
      Modifier.testTag(tag)
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .clickable(enabled, role = Role.Button, onClick = action)
          .background(if (primary && enabled) Touch else ground)
          .heightIn(min = 52.dp)
          .padding(horizontal = 16.dp, vertical = 8.dp),
      Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
      Alignment.CenterVertically,
  ) {
    val color = if (!enabled) DisabledText else if (primary) LabelOnSelected else TextColor
    if (icon != null && !largeText()) Icon(icon, null, Modifier.size(20.dp), color)
    Text(
        title,
        Modifier.weight(1f, fill = false),
        style = inter(17, FontWeight.SemiBold),
        color = color,
        textAlign = TextAlign.Center)
  }
}

/** "Back" or "Close", at the top of a screen of the way in. */
@Composable
fun TopButton(title: String, tag: String, back: Boolean = false, action: () -> Unit) {
  Row(
      Modifier.testTag(tag)
          .clip(RoundedCornerShape(24.dp))
          .clickable(role = Role.Button, onClick = action)
          .sizeIn(minWidth = 64.dp, minHeight = 48.dp)
          .padding(end = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    if (back) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, null, tint = TextColor)
    Text(title, style = inter(17, FontWeight.SemiBold), color = TextColor)
  }
}

@Composable
fun StepRow(number: Int, text: String) {
  Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp)) {
    Box(Modifier.sizeIn(minWidth = 28.dp, minHeight = 28.dp).background(Chip, CircleShape), Alignment.Center) {
      Text("$number", style = inter(15, FontWeight.SemiBold).tabular, color = TextColor)
    }
    Text(text, style = inter(17), color = TextColor)
  }
}

/** A line that says what is missing or wrong; with [limit] in the colour of limits. */
@Composable
fun NoteLine(text: String, icon: ImageVector, modifier: Modifier = Modifier, limit: Boolean = false) {
  val shape = RoundedCornerShape(14.dp)
  Row(
      modifier
          .semantics(mergeDescendants = true) {}
          .fillMaxWidth()
          .background(Chip, shape)
          .border(1.dp, if (limit) Limit else Color.Transparent, shape)
          .padding(horizontal = 16.dp, vertical = 12.dp),
      Arrangement.spacedBy(12.dp),
      Alignment.CenterVertically,
  ) {
    // Where the text is large, the words need the width.
    if (!largeText()) Icon(icon, null, tint = if (limit) Limit else TextColor)
    Text(text, style = inter(15), color = TextColor)
  }
}

/** Filled while connected, a circle while not. */
@Composable
fun Dot(live: Boolean) {
  Canvas(Modifier.size(12.dp).clearAndSetSemantics {}) {
    if (live) drawCircle(Touch)
    else drawCircle(DimText, size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
  }
}

/** Where the mockups have the picture: above the middle, not at the top. */
val aboveMiddle = Modifier.padding(top = 40.dp, bottom = 32.dp)

/** The clip the laptop of [Illustration] shows. */
private val WAVE =
    listOf(0, 2, 6, 16, 10, 34, 28, 46, 36, 50, 30, 24, 14, 18, 40, 20, 78, 34, 56, 40, 22, 10, 4, 0)

/** A computer with a clip on it, and the phone beside it. Only a picture. */
@Composable
fun Illustration(modifier: Modifier = Modifier) {
  Box(modifier.fillMaxWidth(), Alignment.Center) {
    Canvas(Modifier.widthIn(max = 310.dp).fillMaxWidth().aspectRatio(300 / 168f)) {
      val unit = size.width / 300
      fun point(x: Float, y: Float) = Offset(x * unit, y * unit)
      fun box(x: Float, y: Float, width: Float, height: Float, radius: Float, line: Color) {
        val box = Size(width * unit, height * unit)
        val corner = CornerRadius(radius * unit)
        drawRoundRect(LabelOnSelected, point(x, y), box, corner)
        drawRoundRect(line, point(x, y), box, corner, Stroke(2 * unit))
      }
      fun path(points: List<Offset>) =
          Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
          }
      box(24f, 6f, 190f, 122f, 8f, DimText)
      drawPath(path(listOf(point(6f, 134f), point(232f, 134f), point(220f, 146f), point(18f, 146f))), NoFrequency)
      val wave =
          path(listOf(point(40f, 112f)) + WAVE.mapIndexed { i, height -> point(40f + i * 7, 112 - height * 0.85f) })
      drawPath(wave, LowFrequency.copy(alpha = 0.5f))
      drawPath(wave, LowFrequency, style = Stroke(2 * unit))
      box(224f, 40f, 66f, 122f, 13f, TextColor)
      drawCircle(Touch, 17 * unit, point(257f, 104f))
    }
  }
}
