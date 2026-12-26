/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.R
import io.github.basslet.hapticsstudio.units.Mode
import io.github.basslet.hapticsstudio.units.Ring
import io.github.basslet.hapticsstudio.ui.theme.Card
import io.github.basslet.hapticsstudio.ui.theme.DimText
import io.github.basslet.hapticsstudio.ui.theme.LessonText
import io.github.basslet.hapticsstudio.ui.theme.Touch
import io.github.basslet.hapticsstudio.ui.theme.inter

/** Learn: two lessons that are played, and the way to the desktop app. */
@Composable
fun LearnScreen(model: PlayModel) {
  val pop = {
    model.learnPath = model.learnPath.dropLast(1)
    model.arrived()
  }
  // The back gesture is no tap, so it never waits.
  BackHandler(model.learnPath.isNotEmpty() && model.panel == null) { pop() }
  val back = { model.tap(pop) }
  when (val route = model.learnPath.lastOrNull()) {
    null -> Cards(model)
    // Each step starts at its top.
    is LearnRoute.Step -> key(route) { LessonScreen(model, route, back) }
    LearnRoute.MakeYourOwn -> MakeYourOwn(model, back)
  }
}

@Composable
private fun Cards(model: PlayModel) {
  ScrollColumn(stringResource(R.string.tab_learn)) {
    PageTitle(
        stringResource(R.string.tab_learn),
        Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp).testTag("title.learn"))
    for (lesson in Lesson.entries) {
      LessonCard(lesson.title, lesson.subtitle, "learn.${lesson.name.lowercase()}", {
        model.push(LearnRoute.Step(lesson, 0))
      }) { Art(model, lesson) }
    }
    LessonCard(R.string.own_title, R.string.own_subtitle, "learn.own", {
      model.push(LearnRoute.MakeYourOwn)
    }) {
      Illustration(Modifier.width(190.dp).offset(x = 36.dp))
    }
  }
}

@Composable
private fun LessonCard(
    title: Int,
    subtitle: Int,
    tag: String,
    open: () -> Unit,
    art: @Composable () -> Unit,
) {
  Row(
      Modifier.testTag(tag)
          .fillMaxWidth()
          .clip(RoundedCornerShape(16.dp))
          .clickable(role = Role.Button, onClick = open)
          .background(Card)
          .heightIn(min = 176.dp)
          .padding(20.dp),
      Arrangement.spacedBy(12.dp),
  ) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
      Text(stringResource(title), style = inter(24, FontWeight.SemiBold), color = Touch)
      Text(stringResource(subtitle), style = inter(15), color = DimText)
    }
    // Where the text is large, the words need the width.
    if (!largeText()) {
      Box(Modifier.width(152.dp).height(136.dp).clearAndSetSemantics {}, Alignment.Center) { art() }
    }
  }
}

@Composable
private fun Art(model: PlayModel, lesson: Lesson) {
  val id = if (lesson == Lesson.BASICS) "changing" else "oar"
  val clip = model.library.find { it.id == id } ?: return
  when (lesson) {
    Lesson.BASICS -> LessonBars(model, clip, Modifier.fillMaxWidth().height(84.dp))
    Lesson.TIPS -> {
      val ring = Ring(clip.shape, Mode.ONESHOT)
      // Larger than its place: the bars end well inside the canvas.
      Canvas(Modifier.requiredSize(164.dp)) { ring(ring, null, RingStyle.PANEL) }
    }
  }
}

/** Where the desktop app is. Both buttons leave to the system; the text is whole without them. */
@Composable
private fun MakeYourOwn(model: PlayModel, back: () -> Unit) {
  val context = LocalContext.current
  Page(
      pane = R.string.own_title,
      buttons = {
        BigButton(stringResource(R.string.send_link), "own.send", icon = Icons.Outlined.Share) {
          model.tap { context.share(Links.DOWNLOAD) }
        }
        BigButton(
            stringResource(R.string.open_download),
            "own.open",
            primary = false,
            icon = Icons.Outlined.NorthEast) {
              model.tap { context.browse(Links.DOWNLOAD) }
            }
      }) {
    TopButton(stringResource(R.string.tab_learn), "back", back = true, action = back)
    Illustration()
    PageTitle(stringResource(R.string.own_title))
    Paragraph(stringResource(R.string.own_text), style = LessonText)
  }
}
