package com.example.hardware

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.NeonPink
import com.example.ui.theme.NeonVioletBright
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Converts normalized stick offset (-1f..1f) into signed 16-bit DualSense/DualShock axis value.
 */
internal fun normalizedAxisToShort(value: Float): Short {
    val clamped = value.coerceIn(-1f, 1f)
    return (clamped * 32767f).roundToInt().coerceIn(-32767, 32767).toShort()
}

/**
 * Full DualSense / DualShock virtual touch controller overlay bound directly to `ChiakiNativeBridge`.
 * Includes:
 * - D-Pad (Up, Down, Left, Right)
 * - Face buttons (✕, ○, □, △)
 * - Shoulders & Triggers (L1, L2, R1, R2) + L3 / R3
 * - Interactive Left & Right Analog Thumbsticks (real -32767..32767 axes)
 * - PS (Home), Options, Share/Create
 * - Interactive Touchpad (finger touch & drag in 1920x942 PlayStation coordinate space + click)
 *
 * IMPORTANT: Only rendered when `ChiakiNativeBridge.isNativeLibraryLoaded` AND this specific
 * station has an active native Remote Play session — never shown as a dead/mock overlay.
 */
@Composable
fun ConsoleGamepadOverlay(
    onStateChanged: (ChiakiControllerState) -> Unit,
    modifier: Modifier = Modifier
) {
    var pressedMask by remember { mutableIntStateOf(0) }
    var l2Val by remember { mutableIntStateOf(0) }
    var r2Val by remember { mutableIntStateOf(0) }
    var leftStick by remember { mutableStateOf(Pair<Short, Short>(0, 0)) }
    var rightStick by remember { mutableStateOf(Pair<Short, Short>(0, 0)) }
    var touch1 by remember { mutableStateOf(ChiakiTouchPoint()) }
    var nextTouchId by remember { mutableIntStateOf(1) }

    fun emitCurrentState() {
        onStateChanged(
            ChiakiControllerState(
                buttons = pressedMask,
                l2State = l2Val,
                r2State = r2Val,
                leftX = leftStick.first,
                leftY = leftStick.second,
                rightX = rightStick.first,
                rightY = rightStick.second,
                touch1 = touch1
            )
        )
    }

    fun updateButton(bit: Int, down: Boolean) {
        pressedMask = if (down) (pressedMask or bit) else (pressedMask and bit.inv())
        emitCurrentState()
    }

    fun updateTrigger(isL2: Boolean, down: Boolean) {
        if (isL2) l2Val = if (down) 255 else 0 else r2Val = if (down) 255 else 0
        emitCurrentState()
    }

    DisposableEffect(Unit) {
        onDispose {
            // Guarantee zero stuck buttons, triggers, sticks, or touches when overlay hides
            onStateChanged(ChiakiControllerState())
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(6.dp)
            .testTag("console_gamepad_overlay")
    ) {
        val compact = maxHeight < 260.dp
        val circleSize = if (compact) 36.dp else 48.dp
        val stickSize = if (compact) 54.dp else 72.dp
        val dpadRowGap = if (compact) 14.dp else 22.dp
        val pillHeight = if (compact) 28.dp else 34.dp
        val touchpadTopPad = if (compact) 32.dp else 42.dp
        // Top Row: L2/L1, Center (SHARE / PS / OPT), R1/R2
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PadPillButton("L2", l2Val > 0, "pad_l2", heightDp = pillHeight) { updateTrigger(true, it) }
                PadPillButton("L1", (pressedMask and ChiakiButtons.L1) != 0, "pad_l1", heightDp = pillHeight) {
                    updateButton(ChiakiButtons.L1, it)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PadPillButton("SHARE", (pressedMask and ChiakiButtons.SHARE) != 0, "pad_share", heightDp = pillHeight) {
                    updateButton(ChiakiButtons.SHARE, it)
                }
                PadPillButton("PS", (pressedMask and ChiakiButtons.PS) != 0, "pad_ps", accent = NeonVioletBright, heightDp = pillHeight) {
                    updateButton(ChiakiButtons.PS, it)
                }
                PadPillButton("OPT", (pressedMask and ChiakiButtons.OPTIONS) != 0, "pad_options", heightDp = pillHeight) {
                    updateButton(ChiakiButtons.OPTIONS, it)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                PadPillButton("R1", (pressedMask and ChiakiButtons.R1) != 0, "pad_r1", heightDp = pillHeight) {
                    updateButton(ChiakiButtons.R1, it)
                }
                PadPillButton("R2", r2Val > 0, "pad_r2", heightDp = pillHeight) { updateTrigger(false, it) }
            }
        }

        // Upper-Center: Interactive DualSense Touchpad (touch + drag + press button)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = touchpadTopPad),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            VirtualTouchpadSurface(
                isPressed = (pressedMask and ChiakiButtons.TOUCHPAD) != 0,
                touchPoint = touch1,
                heightDp = pillHeight,
                onTouchUpdate = { active, x, y ->
                    if (active) {
                        val id = if (touch1.active) touch1.id else {
                            val allocated = nextTouchId
                            nextTouchId = (nextTouchId + 1) % 127
                            allocated
                        }
                        touch1 = ChiakiTouchPoint(active = true, id = id, x = x, y = y).clamped()
                    } else {
                        touch1 = ChiakiTouchPoint(active = false)
                    }
                    emitCurrentState()
                },
                onPadClickPress = { down -> updateButton(ChiakiButtons.TOUCHPAD, down) }
            )
        }

        // Bottom Left: D-Pad + Left Analog Stick + L3
        Row(
            modifier = Modifier.align(Alignment.BottomStart),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PadCircleButton("▲", (pressedMask and ChiakiButtons.DPAD_UP) != 0, "pad_up", sizeDp = circleSize) {
                    updateButton(ChiakiButtons.DPAD_UP, it)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(dpadRowGap)) {
                    PadCircleButton("◀", (pressedMask and ChiakiButtons.DPAD_LEFT) != 0, "pad_left", sizeDp = circleSize) {
                        updateButton(ChiakiButtons.DPAD_LEFT, it)
                    }
                    PadCircleButton("▶", (pressedMask and ChiakiButtons.DPAD_RIGHT) != 0, "pad_right", sizeDp = circleSize) {
                        updateButton(ChiakiButtons.DPAD_RIGHT, it)
                    }
                }
                PadCircleButton("▼", (pressedMask and ChiakiButtons.DPAD_DOWN) != 0, "pad_down", sizeDp = circleSize) {
                    updateButton(ChiakiButtons.DPAD_DOWN, it)
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                VirtualAnalogStick(
                    label = "L",
                    accent = EmeraldActive,
                    testTag = "pad_left_stick",
                    sizeDp = stickSize,
                    onAxisChanged = { x, y ->
                        leftStick = x to y
                        emitCurrentState()
                    }
                )
                PadPillButton("L3", (pressedMask and ChiakiButtons.L3) != 0, "pad_l3", heightDp = pillHeight) {
                    updateButton(ChiakiButtons.L3, it)
                }
            }
        }

        // Bottom Right: Right Analog Stick + R3 + Face Buttons (△ □ ○ ✕)
        Row(
            modifier = Modifier.align(Alignment.BottomEnd),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                VirtualAnalogStick(
                    label = "R",
                    accent = NeonVioletBright,
                    testTag = "pad_right_stick",
                    sizeDp = stickSize,
                    onAxisChanged = { x, y ->
                        rightStick = x to y
                        emitCurrentState()
                    }
                )
                PadPillButton("R3", (pressedMask and ChiakiButtons.R3) != 0, "pad_r3", heightDp = pillHeight) {
                    updateButton(ChiakiButtons.R3, it)
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PadCircleButton(
                    label = "△",
                    pressed = (pressedMask and ChiakiButtons.PYRAMID) != 0,
                    tag = "pad_triangle",
                    accent = EmeraldActive,
                    sizeDp = circleSize
                ) { updateButton(ChiakiButtons.PYRAMID, it) }
                Row(horizontalArrangement = Arrangement.spacedBy(dpadRowGap)) {
                    PadCircleButton(
                        label = "□",
                        pressed = (pressedMask and ChiakiButtons.BOX) != 0,
                        tag = "pad_square",
                        accent = NeonPink,
                        sizeDp = circleSize
                    ) { updateButton(ChiakiButtons.BOX, it) }
                    PadCircleButton(
                        label = "○",
                        pressed = (pressedMask and ChiakiButtons.MOON) != 0,
                        tag = "pad_circle",
                        accent = Color(0xFFFF6B6B),
                        sizeDp = circleSize
                    ) { updateButton(ChiakiButtons.MOON, it) }
                }
                PadCircleButton(
                    label = "✕",
                    pressed = (pressedMask and ChiakiButtons.CROSS) != 0,
                    tag = "pad_cross",
                    accent = Color(0xFF60A5FA),
                    sizeDp = circleSize
                ) { updateButton(ChiakiButtons.CROSS, it) }
            }
        }
    }
}

@Composable
private fun VirtualAnalogStick(
    label: String,
    accent: Color,
    testTag: String,
    sizeDp: androidx.compose.ui.unit.Dp = 72.dp,
    onAxisChanged: (Short, Short) -> Unit
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp)
            .testTag(testTag)
            .onSizeChanged { boxSize = it }
            .pointerInput(testTag) {
                detectDragGestures(
                    onDragStart = { startPos ->
                        val radius = (minOf(boxSize.width, boxSize.height) / 2f).coerceAtLeast(1f)
                        val center = Offset(boxSize.width / 2f, boxSize.height / 2f)
                        val delta = startPos - center
                        val dist = hypot(delta.x, delta.y)
                        val clamped = if (dist > radius) delta * (radius / dist) else delta
                        knobOffset = clamped
                        onAxisChanged(
                            normalizedAxisToShort(clamped.x / radius),
                            normalizedAxisToShort(clamped.y / radius)
                        )
                    },
                    onDragEnd = {
                        knobOffset = Offset.Zero
                        onAxisChanged(0, 0)
                    },
                    onDragCancel = {
                        knobOffset = Offset.Zero
                        onAxisChanged(0, 0)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val radius = (minOf(boxSize.width, boxSize.height) / 2f).coerceAtLeast(1f)
                        val candidate = knobOffset + dragAmount
                        val dist = hypot(candidate.x, candidate.y)
                        val clamped = if (dist > radius) candidate * (radius / dist) else candidate
                        knobOffset = clamped
                        onAxisChanged(
                            normalizedAxisToShort(clamped.x / radius),
                            normalizedAxisToShort(clamped.y / radius)
                        )
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerRadius = size.minDimension / 2f - 2.dp.toPx()
            drawCircle(
                color = Color.Black.copy(alpha = 0.52f),
                radius = outerRadius,
                center = center
            )
            drawCircle(
                color = accent.copy(alpha = 0.65f),
                radius = outerRadius,
                center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
            )
            val knobCenter = center + knobOffset
            drawCircle(
                color = accent.copy(alpha = 0.78f),
                radius = outerRadius * 0.42f,
                center = knobCenter
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
    }
}

@Composable
private fun VirtualTouchpadSurface(
    isPressed: Boolean,
    touchPoint: ChiakiTouchPoint,
    heightDp: androidx.compose.ui.unit.Dp = 34.dp,
    onTouchUpdate: (active: Boolean, x: Int, y: Int) -> Unit,
    onPadClickPress: (Boolean) -> Unit
) {
    var padSize by remember { mutableStateOf(IntSize.Zero) }

    fun mapOffsetToTouchpad(pos: Offset): Pair<Int, Int> {
        val w = padSize.width.coerceAtLeast(1).toFloat()
        val h = padSize.height.coerceAtLeast(1).toFloat()
        val x = ((pos.x / w).coerceIn(0f, 1f) * ChiakiTouchpadSpec.MAX_X).roundToInt()
        val y = ((pos.y / h).coerceIn(0f, 1f) * ChiakiTouchpadSpec.MAX_Y).roundToInt()
        return x to y
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (touchPoint.active || isPressed) {
                NeonVioletBright.copy(alpha = 0.32f)
            } else {
                Color.Black.copy(alpha = 0.48f)
            },
            border = BorderStroke(
                1.dp,
                if (touchPoint.active || isPressed) NeonVioletBright else TextSecondary.copy(alpha = 0.6f)
            ),
            modifier = Modifier
                .width(120.dp)
                .height(heightDp)
                .testTag("pad_touchpad_surface")
                .onSizeChanged { padSize = it }
                .pointerInput("touchpad_drag") {
                    detectDragGestures(
                        onDragStart = { pos ->
                            val (x, y) = mapOffsetToTouchpad(pos)
                            onTouchUpdate(true, x, y)
                        },
                        onDragEnd = { onTouchUpdate(false, 0, 0) },
                        onDragCancel = { onTouchUpdate(false, 0, 0) },
                        onDrag = { change, _ ->
                            change.consume()
                            val (x, y) = mapOffsetToTouchpad(change.position)
                            onTouchUpdate(true, x, y)
                        }
                    )
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (touchPoint.active) "TOUCH (${touchPoint.x},${touchPoint.y})" else "TOUCHPAD",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = TextPrimary
                )
            }
        }

        PadPillButton("PAD", isPressed, "pad_touchpad_click", accent = NeonVioletBright, heightDp = heightDp) {
            onPadClickPress(it)
        }
    }
}

@Composable
private fun PadCircleButton(
    label: String,
    pressed: Boolean,
    tag: String,
    accent: Color = TextPrimary,
    sizeDp: androidx.compose.ui.unit.Dp = 48.dp,
    onPressChange: (Boolean) -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (pressed) accent.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.52f),
        border = BorderStroke(1.2.dp, accent.copy(alpha = if (pressed) 1f else 0.7f)),
        modifier = Modifier
            .size(sizeDp)
            .testTag(tag)
            .pointerInput(tag) {
                detectTapGestures(
                    onPress = {
                        onPressChange(true)
                        tryAwaitRelease()
                        onPressChange(false)
                    }
                )
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = accent,
                fontSize = if (sizeDp < 42.dp) 14.sp else 17.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PadPillButton(
    label: String,
    pressed: Boolean,
    tag: String,
    accent: Color = TextPrimary,
    heightDp: androidx.compose.ui.unit.Dp = 34.dp,
    onPressChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (pressed) accent.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.58f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
        modifier = Modifier
            .height(heightDp)
            .testTag(tag)
            .pointerInput(tag) {
                detectTapGestures(
                    onPress = {
                        onPressChange(true)
                        tryAwaitRelease()
                        onPressChange(false)
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .background(Color.Transparent)
                .padding(horizontal = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
    }
}
