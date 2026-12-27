/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

@file:OptIn(ExperimentalLayoutApi::class)

package io.github.basslet.hapticsstudio

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.basslet.hapticsstudio.desktop.DesktopModel
import io.github.basslet.hapticsstudio.playback.RenderedClip
import io.github.basslet.hapticsstudio.ui.PlayViewModel
import io.github.basslet.hapticsstudio.ui.ScrollColumn
import io.github.basslet.hapticsstudio.ui.theme.HapticsStudioTheme

/** Only in debug builds: what the motor of a phone can do, one cause at a time. */
class HapticTestActivity : ComponentActivity() {
  private val play: PlayViewModel by viewModels()
  private val link: DesktopModel by viewModels()
  private val bench by lazy { HapticBench(this, play.model.player) }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val bars = SystemBarStyle.dark(Color.TRANSPARENT)
    enableEdgeToEdge(bars, bars)
    // A paired phone has the clips of its project here too.
    link.join(play.model)
    setContent {
      HapticsStudioTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
          HapticTestScreen(bench, (play.model.clips + play.model.library).distinctBy { it.id })
        }
      }
    }
  }

  override fun onStop() {
    super.onStop()
    bench.stop()
  }
}

@Composable
private fun HapticTestScreen(bench: HapticBench, clips: List<RenderedClip>) {
  var id by remember { mutableStateOf<String?>(null) }
  var way by remember { mutableStateOf(Way.APP) }
  var stopsBefore by remember { mutableStateOf(true) }
  val clip = clips.firstOrNull { it.id == id } ?: clips.first()
  Surface(Modifier.safeDrawingPadding(), color = MaterialTheme.colorScheme.background) {
    ScrollColumn("Haptic test") {
      Choices("Clip", clips, clip, { it.name }) { id = it.id }
      if (bench.ways.size > 1) Choices("Method", bench.ways, way, { it.label }) { way = it }
      Buttons("Play", listOf("Once", "Loop", "Stop")) {
        if (it == "Stop") bench.stop() else bench.play(clip, way, repeats = it == "Loop")
      }
      Buttons("Hits by a timer, motor alone, ms apart", HapticBench.PERIODS_MS) {
        bench.hits(clip, way, it, stopsBefore)
      }
      FilterChip(stopsBefore, { stopsBefore = !stopsBefore }, { Text("Stop before each hit") })
      Buttons("As the ring, with sound, ms apart", HapticBench.PERIODS_MS) { bench.ring(clip, it) }
      Buttons("Two hits, motor off between them, ms", HapticBench.GAPS_MS) { bench.pair(it, 0) }
      Buttons("Two hits, 1 of 255 between them, ms", HapticBench.GAPS_MS) { bench.pair(it, 1) }
    }
  }
}

@Composable
private fun <T> Choices(title: String, all: List<T>, chosen: T, name: (T) -> String, pick: (T) -> Unit) {
  Text(title)
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    all.forEach { FilterChip(it == chosen, { pick(it) }, { Text(name(it)) }) }
  }
}

@Composable
private fun <T> Buttons(title: String, all: List<T>, press: (T) -> Unit) {
  Text(title)
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    all.forEach { Button({ press(it) }) { Text("$it") } }
  }
}
