/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package io.github.basslet.hapticsstudio.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.basslet.hapticsstudio.MainActivity
import io.github.basslet.hapticsstudio.playback.Device

/**
 * The screen as a screen reader sees it, and touches as the system sends them. A node is named by
 * its test tag.
 */
object Ui {
  private val automation =
      InstrumentationRegistry.getInstrumentation().uiAutomation.apply {
        serviceInfo =
            serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
      }

  /**
   * Starts Play with the launch arguments of debug builds, after nothing was kept and with the
   * first start over, unless `welcomed` says otherwise.
   */
  fun play(
      vararg extras: Pair<String, Any>,
      keep: Boolean = false,
      run: (ActivityScenario<MainActivity>) -> Unit,
  ) {
    if (!keep) forget()
    val intent = Intent(Device.context, MainActivity::class.java).putExtra("uiTest", true)
    val all = extras.toMutableList()
    if (all.none { it.first == "welcomed" }) all.add("welcomed" to true)
    for ((name, value) in all) {
      when (value) {
        is Boolean -> intent.putExtra(name, value)
        is Int -> intent.putExtra(name, value)
        else -> intent.putExtra(name, value.toString())
      }
    }
    ActivityScenario.launch<MainActivity>(intent).use {
      node(if (("welcomed" to false) in all) "welcome.next" else "tab.play")
      run(it)
    }
  }

  /** As after installing. */
  fun forget() {
    for (name in listOf("play", "app", "computer")) {
      Device.context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
    }
  }

  fun model(activity: ActivityScenario<MainActivity>): PlayModel {
    var model: PlayModel? = null
    activity.onActivity { model = ViewModelProvider(it)[PlayViewModel::class.java].model }
    return model!!
  }

  /**
   * Every node on the screen, in the order a screen reader takes them. [fresh] asks the app for
   * each again, which takes long: what is cached may be from before a panel stopped sliding.
   */
  fun nodes(fresh: Boolean = false, hidden: Boolean = false): List<AccessibilityNodeInfo> {
    val out = mutableListOf<AccessibilityNodeInfo>()
    fun add(node: AccessibilityNodeInfo) {
      if (fresh) node.refresh()
      if (hidden || node.isVisibleToUser) out.add(node)
      for (i in 0 until node.childCount) node.getChild(i)?.let(::add)
    }
    automation.rootInActiveWindow?.let(::add)
    return out
  }

  /** Whether a line of the screen reads exactly this. */
  fun says(text: String) = nodes().any { it.text?.toString() == text }

  fun find(tag: String) = nodes().firstOrNull { it.viewIdResourceName == tag }

  fun node(tag: String): AccessibilityNodeInfo {
    var found: AccessibilityNodeInfo? = null
    Device.until("the node $tag", 10_000) {
      found = find(tag)
      found != null
    }
    return found!!
  }

  /** A node that a screen reader skips, too. */
  fun hidden(tag: String): AccessibilityNodeInfo {
    var found: AccessibilityNodeInfo? = null
    Device.until("the node $tag", 10_000) {
      found = nodes(hidden = true).firstOrNull { it.viewIdResourceName == tag }
      found != null
    }
    return found!!
  }

  /** The window's own node, once there is one: between two windows there is none. */
  fun root(): AccessibilityNodeInfo {
    var found: AccessibilityNodeInfo? = null
    Device.until("a window", 10_000) {
      found = nodes().firstOrNull()
      found != null
    }
    return found!!
  }

  /**
   * Whether every letter of the text of [node] is drawn, and no word is broken; `null` where the
   * tree does not tell, as for a node that is gone: then it is asked for again.
   */
  fun whole(node: AccessibilityNodeInfo): Boolean? {
    node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
    Thread.sleep(500)
    if (!node.refresh()) return null
    val text = node.text?.toString() ?: return null
    val key = AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY
    val range =
        Bundle().apply {
          putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, 0)
          putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, text.length)
        }
    if (!node.refreshWithExtraData(key, range)) return null
    @Suppress("DEPRECATION")
    val letters = node.extras.getParcelableArray(key)?.map { it as RectF? } ?: return null
    val tallest = letters.maxOf { it?.height() ?: 0f }
    return Regex("\\S+").findAll(text).all { word ->
      val boxes = word.range.map { letters[it] }
      boxes.all { it != null && it.height() > 0.9 * tallest && it.top == boxes.first()?.top }
    }
  }

  /** The keyboard goes from control to control, and back, until it is on [tag]. */
  fun tabTo(tag: String) {
    repeat(40) {
      val back = if (it < 20) "" else "combination KEYCODE_SHIFT_LEFT "
      Device.shell("input key${back.ifEmpty { "event " }}KEYCODE_TAB")
      Thread.sleep(200)
      // Fresh: a screen before may have had a node of the same tag.
      if (nodes(fresh = true).any { it.viewIdResourceName == tag && it.isFocused }) return
    }
    error("the keyboard does not reach $tag")
  }

  /** As a screen reader or a paste sets it: typed keys can get lost while a keyboard opens. */
  fun type(tag: String, text: String) {
    Device.until("the field to have the keys", 30_000) { node(tag).also { it.refresh() }.isFocused }
    val value = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
    check(node(tag).performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, value)) { "$tag takes no text" }
  }

  fun screen(): Bitmap = automation.takeScreenshot()

  fun gone(tag: String) = Device.until("$tag to go") { find(tag) == null }

  /** What a screen reader reads of a node and of what it holds. */
  fun words(node: AccessibilityNodeInfo): String {
    val own = listOfNotNull(node.contentDescription, node.text, node.stateDescription)
    val held = (0 until node.childCount).mapNotNull { node.getChild(it) }.map(::words)
    return (own.map { it.toString() } + held).filter { it.isNotEmpty() }.joinToString(" ")
  }

  fun reads(tag: String, expected: String) =
      Device.until("$tag to read $expected, not ${find(tag)?.let(::words)}") {
        find(tag)?.let(::words)?.contains(expected) == true
      }

  /**
   * As a screen reader activates it. The node is asked for again: a cached one may be of a panel or
   * screen that is gone, and takes the action without doing anything.
   */
  fun activate(tag: String) {
    node(tag)
    // A screen that has just arrived takes no tap for this long, and a person is not faster.
    Thread.sleep(ViewConfiguration.getDoubleTapTimeout().toLong())
    Device.until("an action on $tag", 10_000) {
      find(tag)?.takeIf { it.refresh() }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }
  }

  /** As a screen reader turns an adjustable control. */
  fun adjust(tag: String, to: Float) {
    val arguments =
        Bundle().apply {
          putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, to)
        }
    val action = AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id
    check(node(tag).performAction(action, arguments)) { "$tag cannot be adjusted" }
  }

  fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

  fun bounds(tag: String) = bounds(node(tag))

  /** One finger on the screen, which touched [at] on the clock of the system. */
  class Finger(x: Float, y: Float, at: Long = SystemClock.uptimeMillis()) {
    private val down = at
    private var x = x
    private var y = y

    init {
      send(MotionEvent.ACTION_DOWN, down)
    }

    fun move(toX: Float, toY: Float) {
      x = toX
      y = toY
      send(MotionEvent.ACTION_MOVE)
    }

    fun up() = send(MotionEvent.ACTION_UP)

    fun cancel() = send(MotionEvent.ACTION_CANCEL)

    /** A second finger touches [otherX], [otherY] and lifts again while this one stays. */
    fun second(otherX: Float, otherY: Float) {
      val fingers =
          Array(2) { i ->
            MotionEvent.PointerProperties().apply {
              id = i
              toolType = MotionEvent.TOOL_TYPE_FINGER
            }
          }
      val places =
          arrayOf(x to y, otherX to otherY)
              .map { (atX, atY) ->
                MotionEvent.PointerCoords().apply {
                  this.x = atX
                  this.y = atY
                  pressure = 1f
                  size = 1f
                }
              }
              .toTypedArray()
      for (action in listOf(MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP)) {
        inject(
            MotionEvent.obtain(
                down, SystemClock.uptimeMillis(),
                action or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, fingers, places,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0))
      }
    }

    private fun send(action: Int, time: Long = SystemClock.uptimeMillis()) {
      val event = MotionEvent.obtain(down, time, action, x, y, 0)
      event.source = InputDevice.SOURCE_TOUCHSCREEN
      inject(event)
    }
  }

  private fun inject(event: MotionEvent) {
    val action = MotionEvent.actionToString(event.action)
    check(automation.injectInputEvent(event, true)) { "the system did not take $action" }
    event.recycle()
  }

  /** The frame of a node that has stopped moving: a panel slides in. */
  private fun still(tag: String): Rect {
    var last = Rect()
    Device.until("$tag to stand still", 10_000) {
      val now = bounds(node(tag).also { it.refresh() })
      Thread.sleep(100)
      (now == last).also { last = now }
    }
    return last
  }

  fun touch(tag: String): Finger {
    val box = still(tag)
    return Finger(box.exactCenterX(), box.exactCenterY())
  }

  fun tap(tag: String) = touch(tag).up()

  fun swipe(tag: String, dx: Float, dy: Float = 0f) {
    val box = bounds(tag)
    val finger = Finger(box.exactCenterX(), box.exactCenterY())
    for (step in 1..10) finger.move(box.exactCenterX() + dx * step / 10, box.exactCenterY() + dy * step / 10)
    finger.up()
  }

  val density: Float
    get() = Device.context.resources.displayMetrics.density
}
