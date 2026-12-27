/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.phonehapticstest

import android.app.Activity
import android.os.Bundle
import android.os.VibratorManager
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView

private val PERIODS_MS = listOf(200, 150, 100, 80, 64, 50)
private val GAPS_MS = listOf(10, 15, 20, 30, 50, 70, 80, 100)
private val SHARPNESSES = listOf(0f, 0.5f, 1f)
private val OFF_FROM_MS = listOf(15L, 20L, 30L, 50L, 65L, 80L, 100L, 150L, 200L)

/** One screen: choose a clip and a way, press a button, read the log. */
class MainActivity : Activity() {
  private val vibrator by lazy { getSystemService(VibratorManager::class.java).defaultVibrator }
  private val bench by lazy { Bench(vibrator) }
  private lateinit var column: LinearLayout

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // A screen that turns off would end the run.
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    setContentView(
        ScrollView(this).apply {
          fitsSystemWindows = true
          addView(column)
        })
    screen()
  }

  override fun onStop() {
    super.onStop()
    bench.stop()
  }

  private fun screen() {
    val clip = picker("Clip", CLIPS, CLIPS[0])
    val way = picker("Way", Way.entries, Way.WAVEFORM_OFF)
    val offFrom = picker("0 from a silence of this many ms", OFF_FROM_MS, 80L)
    val sharpness = picker("Sharpness of an envelope", SHARPNESSES, 0.5f)
    val cancels = box("Cancel before each hit", true)
    val sound = box("With sound", false)
    fun choice() =
        Choice(
            clip.selectedItem as Clip,
            way.selectedItem as Way,
            offFrom.selectedItem as Long,
            sharpness.selectedItem as Float,
            cancels.isChecked,
            sound.isChecked)

    buttons("Play", listOf("Once", "Loop", "Stop")) {
      if (it == "Stop") bench.stop() else bench.play(choice(), repeats = it == "Loop")
    }
    buttons("20 hits by a timer, ms apart", PERIODS_MS) { bench.hits(choice(), it) }
    buttons("Two hits, motor off between them, gap in ms", GAPS_MS) { bench.pair(it, 0) }
    buttons("Two hits, 1 of 255 between them, gap in ms", GAPS_MS) { bench.pair(it, 1) }
    val values = TextView(this)
    val read = {
      values.text = report(vibrator)
      log(values.text.toString().replace("\n", "; "))
    }
    buttons("The vibrator", listOf("Read its values")) { read() }
    add(values)
    read()
  }

  private fun add(view: View) = column.addView(view)

  private fun title(text: String) = add(TextView(this).apply { this.text = "\n$text" })

  private fun <T> picker(title: String, all: List<T>, chosen: T): Spinner {
    title(title)
    val spinner = Spinner(this)
    spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, all)
    spinner.setSelection(all.indexOf(chosen))
    add(spinner)
    return spinner
  }

  private fun box(text: String, checked: Boolean): CheckBox {
    val box = CheckBox(this)
    box.text = text
    box.isChecked = checked
    add(box)
    return box
  }

  private fun <T> buttons(title: String, all: List<T>, press: (T) -> Unit) {
    title(title)
    for (part in all.chunked(3)) {
      val row = LinearLayout(this)
      for (item in part) {
        val button = Button(this)
        button.text = "$item"
        button.setOnClickListener { press(item) }
        row.addView(button, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
      }
      add(row)
    }
  }
}
