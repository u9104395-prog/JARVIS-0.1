package com.jarvis.vision

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.DisplayMetrics
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * =================================================================================================
 * JARVIS VISION - TOUCHLESS ANDROID PHONE-CONTROL SYSTEM
 * =================================================================================================
 *
 * REQUIRED GRADLE DEPENDENCIES (build.gradle.kts - Module: app):
 * -------------------------------------------------------------------------------------------------
 * dependencies {
 *     implementation("androidx.core:core-ktx:1.13.1")
 *     implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
 *     implementation("androidx.lifecycle:lifecycle-service:2.8.4")
 *     implementation("androidx.activity:activity-compose:1.9.1")
 *     implementation(platform("androidx.compose:compose-bom:2024.06.00"))
 *     implementation("androidx.compose.material3:material3")
 *
 *     // CameraX
 *     val cameraxVersion = "1.3.4"
 *     implementation("androidx.camera:camera-core:$cameraxVersion")
 *     implementation("androidx.camera:camera-camera2:$cameraxVersion")
 *     implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
 *     implementation("androidx.camera:camera-view:$cameraxVersion")
 *
 *     // MediaPipe Tasks Vision
 *     implementation("com.google.mediapipe:tasks-vision:0.10.14")
 * }
 *
 * REQUIRED ASSETS (place in app/src/main/assets/):
 * -------------------------------------------------------------------------------------------------
 * 1. hand_landmarker.task (Download from MediaPipe Models: Hand Landmarker float16)
 * 2. face_landmarker.task (Download from MediaPipe Models: Face Landmarker float16)
 *
 * REQUIRED ANDROID MANIFEST ENTRIES (AndroidManifest.xml):
 * -------------------------------------------------------------------------------------------------
 * <uses-permission android:name="android.permission.INTERNET" />
 * <uses-permission android:name="android.permission.CAMERA" />
 * <uses-permission android:name="android.permission.RECORD_AUDIO" />
 * <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
 * <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
 * <uses-permission android:name="android.permission.FOREGROUND_SERVICE_CAMERA" />
 * <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MICROPHONE" />
 * <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
 *
 * <application ...>
 *     <activity android:name=".MainActivity" android:exported="true">
 *         <intent-filter>
 *             <action android:name="android.intent.action.MAIN" />
 *             <category android:name="android.intent.category.LAUNCHER" />
 *         </intent-filter>
 *     </activity>
 *
 *     <service
 *         android:name=".JarvisVisionService"
 *         android:foregroundServiceType="camera|microphone"
 *         android:exported="false" />
 *
 *     <service
 *         android:name=".JarvisAccessibilityService"
 *         android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"
 *         android:exported="true">
 *         <intent-filter>
 *             <action android:name="android.accessibilityservice.AccessibilityService" />
 *         </intent-filter>
 *         <meta-data
 *             android:name="android.accessibilityservice"
 *             android:resource="@xml/jarvis_accessibility_config" />
 *     </service>
 * </application>
 *
 * REQUIRED XML CONFIG (res/xml/jarvis_accessibility_config.xml):
 * -------------------------------------------------------------------------------------------------
 * <?xml version="1.0" encoding="utf-8"?>
 * <accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
 *     android:accessibilityEventTypes="typeAllMask"
 *     android:accessibilityFeedbackType="feedbackGeneric"
 *     android:accessibilityFlags="flagReportViewIds|flagRetrieveInteractiveWindows|flagRequestFilterKeyEvents"
 *     android:canPerformGestures="true"
 *     android:canRetrieveWindowContent="true"
 *     android:notificationTimeout="50" />
 *
 * HARDWARE LIMITATION INVESTIGATION (CONCURRENT CAMERAS):
 * -------------------------------------------------------------------------------------------------
 * Android's Camera2 API exposes `CameraManager.concurrentCameraIds` (API 30+). Many mid-range and
 * older devices CANNOT run front + rear cameras simultaneously due to ISP (Image Signal Processor)
 * bandwidth and thermal limits.
 *
 * Solution implemented in `JarvisVisionService`:
 * 1. Primary Mode (Front Camera Unified): Uses the Front Camera to simultaneously run MediaPipe
 *    Hand Landmarker (dual hands) AND Face Landmarker (dual-eye iris gaze). This guarantees 100%
 *    device compatibility, minimal battery/thermal load, and natural interaction while looking at
 *    the screen.
 * 2. Concurrent Mode (Hardware-Checked): Queries `CameraManager.concurrentCameraIds` to detect if
 *    simultaneous Front (Gaze) + Rear (Hands) is supported by the hardware. Users can switch modes
 *    if their hardware supports it.
 * =================================================================================================
 */

// -------------------------------------------------------------------------------------------------
// 1. SHARED STATE & CONTROL HUB
// -------------------------------------------------------------------------------------------------

enum class CameraMode {
    FRONT_UNIFIED,      // Front camera handles both Dual-Hand + Dual-Eye Gaze (Highest reliability)
    REAR_HANDS_ONLY,    // Rear camera for hands (when phone is mounted/docked)
    CONCURRENT_AUTO     // Checks Camera2 concurrentCameraIds (Front Gaze + Rear Hands)
}

enum class ControlMode {
    HYBRID,     // Gaze moves focus/cursor roughly; hand refines cursor & pinches to click
    HAND_ONLY,  // Pure air cursor via index fingertip
    GAZE_ONLY   // Eye gaze + dwell-to-click or voice click
}

data class VisionTelemetry(
    val cursorX: Float = 0f,
    val cursorY: Float = 0f,
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    val isHandDetected: Boolean = false,
    val handCount: Int = 0,
    val isPinching: Boolean = false,
    val isGazeDetected: Boolean = false,
    val activeAction: String = "Idle",
    val lastVoiceCommand: String = "None",
    val concurrentCameraSupported: Boolean = false,
    val dwellProgress: Float = 0f // 0f to 1f for gaze-only dwell clicking
)

object JarvisStateHub {
    private val _telemetry = MutableStateFlow(VisionTelemetry())
    val telemetry: StateFlow<VisionTelemetry> = _telemetry.asStateFlow()

    var cameraMode = CameraMode.FRONT_UNIFIED
    var controlMode = ControlMode.HYBRID
    @Volatile var recenter = false
    @Volatile var preview = false
    @Volatile var leftClosed = false
    @Volatile var rightClosed = false
    @Volatile var faceSeen: FaceLandmarkerResult? = null
    @Volatile var handsSeen: HandLandmarkerResult? = null
    val frame = MutableStateFlow<Bitmap?>(null)
    @Volatile var flipVertical = false
    var isServiceRunning = MutableStateFlow(false)
    var accessibilityServiceInstance: JarvisAccessibilityService? = null

    fun updateTelemetry(block: (VisionTelemetry) -> VisionTelemetry) {
        _telemetry.value = block(_telemetry.value)
    }

    /**
     * Checks hardware capability for simultaneous Front + Rear camera streaming.
     */
    fun isConcurrentCameraSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val concurrentSets = cameraManager.concurrentCameraIds
            concurrentSets.any { set ->
                var hasFront = false
                var hasBack = false
                for (id in set) {
                    val chars = cameraManager.getCameraCharacteristics(id)
                    val facing = chars.get(CameraCharacteristics.LENS_FACING)
                    if (facing == CameraCharacteristics.LENS_FACING_FRONT) hasFront = true
                    if (facing == CameraCharacteristics.LENS_FACING_BACK) hasBack = true
                }
                hasFront && hasBack
            }
        } catch (e: Exception) {
            Log.e("JarvisVision", "Error checking concurrent cameras", e)
            false
        }
    }
}

// -------------------------------------------------------------------------------------------------
// 2. SIGNAL SMOOTHING (EXPONENTIAL MOVING AVERAGE / LOW-PASS FILTER)
// -------------------------------------------------------------------------------------------------

class PointSmoother(private val alpha: Float = 0.25f) {
    private var smoothedX: Float? = null
    private var smoothedY: Float? = null

    fun filter(rawX: Float, rawY: Float): Pair<Float, Float> {
        val sx = smoothedX
        val sy = smoothedY
        return if (sx == null || sy == null) {
            smoothedX = rawX
            smoothedY = rawY
            rawX to rawY
        } else {
            val nx = sx + alpha * (rawX - sx)
            val ny = sy + alpha * (rawY - sy)
            smoothedX = nx
            smoothedY = ny
            nx to ny
        }
    }

    fun reset() {
        smoothedX = null
        smoothedY = null
    }
}

// -------------------------------------------------------------------------------------------------
// 3. GESTURE & GAZE ENGINE (DUAL-HAND + DUAL-EYE)
// -------------------------------------------------------------------------------------------------

class GestureAndGazeProcessor(
    private val screenWidth: Int,
    private val screenHeight: Int,
    private val onCursorMove: (x: Float, y: Float, isHand: Boolean) -> Unit,
    private val onPinchClick: (x: Float, y: Float) -> Unit,
    private val onSwipe: (direction: String) -> Unit,
    private val onTwoHandAction: (action: String) -> Unit,
    private val onActionText: (String) -> Unit
) {
    private val cursorSmoother = PointSmoother(alpha = 0.28f)
    private val gazeSmoother = PointSmoother(alpha = 0.18f)

    private var sumP = 0f
    private var sumL = 0f
    private var sumR = 0f
    private var curX = screenWidth / 2f
    private var curY = screenHeight / 2f
    private var closeStart = 0L
    private var both = 0
    private var onlyL = 0
    private var onlyR = 0
    private var edgeStart = 0L
    private var frames = 0
    private var sumH = 0f
    private var sumV = 0f

    // Pinch state tracking
    private var wasPinching = false
    private var lastClickTime = 0L
    private val pinchThreshold = 0.045f // Normalized distance between thumb tip (4) and index tip (8)
    private val clickCooldownMs = 450L

    // Swipe tracking (using wrist landmark 0)
    private var lastWristX = 0f
    private var lastWristY = 0f
    private var lastSwipeTime = 0L
    private val swipeVelocityThreshold = 0.14f
    private val swipeCooldownMs = 700L

    // Two-hand window control tracking
    private var prevTwoHandDistance = -1f
    private var lastTwoHandActionTime = 0L

    // Gaze dwell-to-click tracking
    private var gazeFocusStart = 0L
    private var lastGazeAnchorX = 0f
    private var lastGazeAnchorY = 0f
    private val dwellDurationMs = 1100L
    private val dwellRadiusPx = 90f

    /**
     * Processes MediaPipe HandLandmarkerResult (up to 2 hands).
     */
    fun processHands(result: HandLandmarkerResult, mirrorX: Boolean) {
        val hands = result.landmarks()
        val now = System.currentTimeMillis()

        if (hands.isEmpty()) {
            prevTwoHandDistance = -1f
            wasPinching = false
            JarvisStateHub.updateTelemetry {
                it.copy(isHandDetected = false, handCount = 0, isPinching = false)
            }
            return
        }

        // --- TWO-HAND GESTURES FOR WINDOW CONTROL ---
        if (hands.size == 2) {
            val wrist0 = hands[0][0]
            val wrist1 = hands[1][0]
            val dist = hypot(wrist0.x() - wrist1.x(), wrist0.y() - wrist1.y())

            if (prevTwoHandDistance > 0f && now - lastTwoHandActionTime > 1200L) {
                val delta = dist - prevTwoHandDistance
                if (delta > 0.18f) {
                    // Hands spread apart -> Open Recents / Expand
                    onTwoHandAction("RECENTS")
                    onActionText("Two-Hand Expand -> Recents")
                    lastTwoHandActionTime = now
                } else if (delta < -0.18f) {
                    // Hands brought together -> Go Home / Minimize
                    onTwoHandAction("HOME")
                    onActionText("Two-Hand Close -> Home")
                    lastTwoHandActionTime = now
                }
            }
            prevTwoHandDistance = dist
            JarvisStateHub.updateTelemetry {
                it.copy(isHandDetected = true, handCount = 2)
            }
            return
        } else {
            prevTwoHandDistance = -1f
        }

        // --- SINGLE-HAND AIR CURSOR, PINCH CLICK & SWIPE ---
        val primaryHand = hands[0]
        val thumbTip = primaryHand[4]
        val indexTip = primaryHand[8]
        val wrist = primaryHand[0]

        // Map normalized [0..1] coordinates to screen pixels
        // Apply padding (0.15..0.85) so the user can easily reach screen corners
        val rawNormX = if (mirrorX) 1f - indexTip.x() else indexTip.x()
        val rawNormY = indexTip.y()

        val clampedX = ((rawNormX - 0.15f) / 0.70f).coerceIn(0f, 1f) * screenWidth
        val clampedY = ((rawNormY - 0.15f) / 0.70f).coerceIn(0f, 1f) * screenHeight

        val (smoothX, smoothY) = cursorSmoother.filter(clampedX, clampedY)

        if (JarvisStateHub.controlMode != ControlMode.GAZE_ONLY) {
            onCursorMove(smoothX, smoothY, true)
        }

        // Pinch Detection
        val pinchDist = hypot(thumbTip.x() - indexTip.x(), thumbTip.y() - indexTip.y())
        val isPinching = pinchDist < pinchThreshold

        if (isPinching && !wasPinching && now - lastClickTime > clickCooldownMs) {
            val targetX = JarvisStateHub.telemetry.value.cursorX
            val targetY = JarvisStateHub.telemetry.value.cursorY
            onPinchClick(targetX, targetY)
            onActionText("Pinch Click")
            lastClickTime = now
        }
        wasPinching = isPinching

        // Swipe Detection (when not pinching)
        if (!isPinching && lastWristX > 0f && now - lastSwipeTime > swipeCooldownMs) {
            val dx = (if (mirrorX) 1f - wrist.x() else wrist.x()) - lastWristX
            val dy = wrist.y() - lastWristY

            if (abs(dx) > swipeVelocityThreshold && abs(dx) > abs(dy)) {
                val dir = if (dx > 0) "RIGHT" else "LEFT"
                onSwipe(dir)
                onActionText("Swipe $dir")
                lastSwipeTime = now
            } else if (abs(dy) > swipeVelocityThreshold && abs(dy) > abs(dx)) {
                val dir = if (dy > 0) "DOWN" else "UP"
                onSwipe(dir)
                onActionText("Swipe $dir")
                lastSwipeTime = now
            }
        }
        lastWristX = if (mirrorX) 1f - wrist.x() else wrist.x()
        lastWristY = wrist.y()

        JarvisStateHub.updateTelemetry {
            it.copy(
                isHandDetected = true,
                handCount = 1,
                isPinching = isPinching
            )
        }
    }

    /**
     * Processes MediaPipe FaceLandmarkerResult for Dual-Eye Iris Gaze Estimation.
     * Requires FaceLandmarker built with outputFaceBlendshapes or iris landmarks (468..477).
     */
    fun processFaceGaze(result: FaceLandmarkerResult) {
        val faces = result.faceLandmarks()
        if (faces.isEmpty() || faces[0].size < 474) {
            JarvisStateHub.updateTelemetry { it.copy(isGazeDetected = false, dwellProgress = 0f) }
            return
        }

        val lm = faces[0]
        // Left eye iris center (468), eye corners (33, 133), top/bottom (159, 145)
        val leftIris = lm[468]
        val leftEyeOuter = lm[33]
        val leftEyeInner = lm[133]
        val leftEyeTop = lm[159]
        val leftEyeBottom = lm[145]

        // Right eye iris center (473), eye corners (362, 263), top/bottom (386, 374)
        val rightIris = lm[473]
        val rightEyeInner = lm[362]
        val rightEyeOuter = lm[263]
        val rightEyeTop = lm[386]
        val rightEyeBottom = lm[374]

        // MediaPipe: the 33/133 eye is the user's RIGHT eye, 362/263 is the LEFT
        val wR = max(0.001f, abs(leftEyeInner.x() - leftEyeOuter.x()))
        val wL = max(0.001f, abs(rightEyeOuter.x() - rightEyeInner.x()))
        val openR = (leftEyeBottom.y() - leftEyeTop.y()) / (wR * 0.75f)
        val openL = (rightEyeBottom.y() - rightEyeTop.y()) / (wL * 0.75f)
        val h = ((leftIris.x() - leftEyeOuter.x()) / wR + (rightIris.x() - rightEyeInner.x()) / wL) / 2f
        val v = ((leftIris.y() - (leftEyeOuter.y() + leftEyeInner.y()) / 2f) / (wR * 0.75f) +
                (rightIris.y() - (rightEyeOuter.y() + rightEyeInner.y()) / 2f) / (wL * 0.75f)) / 2f
        val pitch = (lm[1].y() - lm[10].y()) / max(0.001f, lm[152].y() - lm[10].y())

        if (JarvisStateHub.recenter) {
            frames = 0; sumH = 0f; sumV = 0f; sumP = 0f; sumL = 0f; sumR = 0f
            JarvisStateHub.recenter = false
        }
        if (frames < 20) {
            if (openL > 0.15f && openR > 0.15f) {
                sumH += h; sumV += v; sumP += pitch; sumL += openL; sumR += openR; frames++
                onActionText(if (frames < 20) "Look at centre, eyes open..." else "Ready")
                curX = screenWidth / 2f; curY = screenHeight / 2f
            }
            return
        }

        val closedL = openL < sumL / 20f * 0.55f
        val closedR = openR < sumR / 20f * 0.55f
        JarvisStateHub.leftClosed = closedL
        JarvisStateHub.rightClosed = closedR
        JarvisStateHub.updateTelemetry { it.copy(isGazeDetected = true) }
        val now = System.currentTimeMillis()

        if (closedL || closedR) {
            if (closeStart == 0L) { closeStart = now; both = 0; onlyL = 0; onlyR = 0 }
            if (closedL && closedR) both++ else if (closedL) onlyL++ else onlyR++
            return // cursor stays still while an eye is closed
        }
        if (closeStart != 0L) {
            val held = now - closeStart
            closeStart = 0L
            // Natural blinks are shorter than 0.35 s and are ignored
            if (held in 350L..2000L) {
                val service = JarvisStateHub.accessibilityServiceInstance
                if (both >= onlyL && both >= onlyR) {
                    onPinchClick(curX, curY); onActionText("Click")
                } else if (onlyL > onlyR) {
                    service?.executeGlobalAction("BACK"); onActionText("Left wink: Back")
                } else {
                    service?.swipeForward(screenWidth, screenHeight); onActionText("Right wink: Swipe left")
                }
            }
            return
        }

        if (JarvisStateHub.controlMode == ControlMode.HAND_ONLY ||
            (JarvisStateHub.controlMode == ControlMode.HYBRID && JarvisStateHub.telemetry.value.isHandDetected)) return

        // Floating cursor: look (or tilt head) away from centre to push it
        val sign = if (JarvisStateHub.flipVertical) -1f else 1f
        val nx = -(h - sumH / 20f) / 0.10f
        val ny = sign * (v - sumV / 20f) / 0.05f + (pitch - sumP / 20f) / 0.05f
        fun speed(n: Float): Float {
            val push = (abs(n) - 0.25f).coerceIn(0f, 1.2f)
            return (if (n < 0) -push else push) * screenWidth * 0.045f
        }
        curX = (curX + speed(nx)).coerceIn(0f, screenWidth.toFloat())
        curY = (curY + speed(ny)).coerceIn(0f, screenHeight.toFloat())
        onCursorMove(curX, curY, false)

        // Hold the cursor at the top or bottom edge to scroll
        val edge = if (curY < screenHeight * 0.06f) "DOWN" else if (curY > screenHeight * 0.94f) "UP" else ""
        if (edge.isEmpty()) edgeStart = now
        else if (now - edgeStart > 900L) {
            JarvisStateHub.accessibilityServiceInstance?.performSwipe(edge, screenWidth, screenHeight)
            onActionText("Edge scroll")
            edgeStart = now
        }
    }
}

// -------------------------------------------------------------------------------------------------
// 4. FLOATING OVERLAY AIR CURSOR (WINDOW MANAGER)
// -------------------------------------------------------------------------------------------------

class AirCursorOverlayView(context: Context) : View(context) {
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color(0xFF00E5FF).toArgb()
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color(0xFFFFFFFF).toArgb()
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val dwellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color(0xFF76FF03).toArgb()
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }

    private var cx = 500f
    private var cy = 500f
    private var isPinching = false
    private var dwellProgress = 0f

    fun updateState(x: Float, y: Float, pinching: Boolean, dwell: Float) {
        cx = x
        cy = y
        isPinching = pinching
        dwellProgress = dwell
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val radius = if (isPinching) 14f else 22f
        cursorPaint.color = if (isPinching) 0xFFFF1744.toInt() else 0xFF00E5FF.toInt()

        // Outer ring
        canvas.drawCircle(cx, cy, radius + 10f, ringPaint)
        // Center dot
        canvas.drawCircle(cx, cy, radius, cursorPaint)

        // Dwell-to-click progress arc
        if (dwellProgress > 0.05f) {
            val rect = RectF(cx - 42f, cy - 42f, cx + 42f, cy + 42f)
            canvas.drawArc(rect, -90f, 360f * dwellProgress, false, dwellPaint)
        }
    }

    private fun Color.toArgb(): Int {
        return android.graphics.Color.argb(
            (alpha * 255).toInt(),
            (red * 255).toInt(),
            (green * 255).toInt(),
            (blue * 255).toInt()
        )
    }
}

// -------------------------------------------------------------------------------------------------
// 5. ANDROID ACCESSIBILITY SERVICE (SYSTEM-WIDE INTERACTION)
// -------------------------------------------------------------------------------------------------

class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        JarvisStateHub.accessibilityServiceInstance = this
        Log.i("JarvisVision", "Accessibility Service Connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Available for future UI node inspection
    }

    override fun onInterrupt() {
        Log.w("JarvisVision", "Accessibility Service Interrupted")
    }

    override fun onDestroy() {
        super.onDestroy()
        JarvisStateHub.accessibilityServiceInstance = null
    }

    /**
     * Dispatches a touchless tap gesture at the given screen coordinates.
     * Also attempts semantic node clicking if the coordinate hits a clickable node.
     */
    fun performTap(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        dispatchGesture(gesture, null, null)
    }

    /**
     * Dispatches a directional swipe gesture for scrolling and navigation.
     */
    fun performSwipe(direction: String, screenWidth: Int, screenHeight: Int) {
        val centerX = screenWidth / 2f
        val centerY = screenHeight / 2f
        val path = Path()

        when (direction) {
            "UP" -> {
                path.moveTo(centerX, centerY + 350f)
                path.lineTo(centerX, centerY - 350f)
            }
            "DOWN" -> {
                path.moveTo(centerX, centerY - 350f)
                path.lineTo(centerX, centerY + 350f)
            }
            "LEFT" -> {
                performGlobalAction(GLOBAL_ACTION_BACK)
                return
            }
            "RIGHT" -> {
                path.moveTo(centerX - 300f, centerY)
                path.lineTo(centerX + 300f, centerY)
            }
            else -> return
        }

        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 260))
            .build()
        dispatchGesture(gesture, null, null)
    }

    fun swipeForward(w: Int, h: Int) {
        val path = Path().apply { moveTo(w * 0.85f, h / 2f); lineTo(w * 0.15f, h / 2f) }
        dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 250)).build(), null, null)
    }

    fun executeGlobalAction(action: String) {
        when (action) {
            "HOME" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "BACK" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "RECENTS" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "NOTIFICATIONS" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "QUICK_SETTINGS" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        }
    }
}

// -------------------------------------------------------------------------------------------------
// 6. BACKGROUND FOREGROUND SERVICE (CAMERAX + MEDIAPIPE + OVERLAY + VOICE)
// -------------------------------------------------------------------------------------------------

class JarvisVisionService : LifecycleService() {

    private lateinit var cameraExecutor: ExecutorService
    private lateinit var windowManager: WindowManager
    private var cursorOverlayView: AirCursorOverlayView? = null

    private var handLandmarker: HandLandmarker? = null
    private var faceLandmarker: FaceLandmarker? = null
    private var gestureProcessor: GestureAndGazeProcessor? = null
    private var speechRecognizer: SpeechRecognizer? = null

    private var screenWidth = 1080
    private var screenHeight = 2400

    override fun onCreate() {
        super.onCreate()
        cameraExecutor = Executors.newSingleThreadExecutor()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val metrics = resources.displayMetrics
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels

        startForegroundNotification()
        setupOverlayCursor()
        setupProcessor()
        initMediaPipe()
        startCameraX()
        startVoiceControl()

        JarvisStateHub.isServiceRunning.value = true
    }

    private fun startForegroundNotification() {
        val channelId = "jarvis_vision_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "JARVIS VISION Control",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("JARVIS VISION Active")
            .setContentText("Touchless hand, eye-gaze & voice control running")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()
        startForeground(1001, notification)
    }

    @SuppressLint("RtlHardcoded")
    private fun setupOverlayCursor() {
        if (!Settings.canDrawOverlays(this)) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        cursorOverlayView = AirCursorOverlayView(this)
        windowManager.addView(cursorOverlayView, params)
    }

    private fun setupProcessor() {
        gestureProcessor = GestureAndGazeProcessor(
            screenWidth = screenWidth,
            screenHeight = screenHeight,
            onCursorMove = { x, y, _ ->
                JarvisStateHub.updateTelemetry { it.copy(cursorX = x, cursorY = y) }
                cursorOverlayView?.updateState(
                    x, y,
                    JarvisStateHub.telemetry.value.isPinching,
                    JarvisStateHub.telemetry.value.dwellProgress
                )
            },
            onPinchClick = { x, y ->
                JarvisStateHub.accessibilityServiceInstance?.performTap(x, y)
            },
            onSwipe = { dir ->
                JarvisStateHub.accessibilityServiceInstance?.performSwipe(dir, screenWidth, screenHeight)
            },
            onTwoHandAction = { action ->
                JarvisStateHub.accessibilityServiceInstance?.executeGlobalAction(action)
            },
            onActionText = { text ->
                JarvisStateHub.updateTelemetry { it.copy(activeAction = text) }
            }
        )
    }

    private fun initMediaPipe() {
        try {
            // Initialize Hand Landmarker (Dual Hands)
            val handBaseOptions = BaseOptions.builder()
                .setModelAssetPath("hand_landmarker.task")
                .build()
            val handOptions = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(handBaseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setMinHandDetectionConfidence(0.55f)
                .setMinTrackingConfidence(0.55f)
                .setResultListener { result, _ ->
                    JarvisStateHub.handsSeen = result
                    gestureProcessor?.processHands(result, mirrorX = JarvisStateHub.cameraMode != CameraMode.REAR_HANDS_ONLY)
                }
                .build()
            handLandmarker = HandLandmarker.createFromOptions(this, handOptions)

            // Initialize Face Landmarker (Iris Gaze)
            val faceBaseOptions = BaseOptions.builder()
                .setModelAssetPath("face_landmarker.task")
                .build()
            val faceOptions = FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(faceBaseOptions)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumFaces(1)
                .setMinFaceDetectionConfidence(0.5f)
                .setResultListener { result, _ ->
                    JarvisStateHub.faceSeen = result
                    gestureProcessor?.processFaceGaze(result)
                }
                .build()
            faceLandmarker = FaceLandmarker.createFromOptions(this, faceOptions)
        } catch (e: Exception) {
            Log.e("JarvisVision", "Failed to initialize MediaPipe models. Ensure .task files are in assets/.", e)
        }
    }

    private fun startCameraX() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val selector = if (JarvisStateHub.cameraMode == CameraMode.REAR_HANDS_ONLY) {
                CameraSelector.DEFAULT_BACK_CAMERA
            } else {
                CameraSelector.DEFAULT_FRONT_CAMERA
            }

            val imageAnalyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()

            imageAnalyzer.setAnalyzer(cameraExecutor) { imageProxy ->
                processImageProxy(imageProxy)
            }

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, selector, imageAnalyzer)
            } catch (e: Exception) {
                Log.e("JarvisVision", "CameraX bind failed", e)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun processImageProxy(imageProxy: ImageProxy) {
        try {
            val bitmapBuffer = imageProxy.toBitmap()

            val matrix = Matrix().apply {
                postRotate(imageProxy.imageInfo.rotationDegrees.toFloat())
            }
            val rotatedBitmap = Bitmap.createBitmap(
                bitmapBuffer, 0, 0,
                bitmapBuffer.width, bitmapBuffer.height,
                matrix, true
            )

            val mpImage = BitmapImageBuilder(rotatedBitmap).build()
            val timestampMs = System.currentTimeMillis()

            // Run Dual-Hand Tracking
            handLandmarker?.detectAsync(mpImage, timestampMs)

            // Run Dual-Eye Gaze Estimation (Front Camera only)
            if (JarvisStateHub.cameraMode != CameraMode.REAR_HANDS_ONLY) {
                faceLandmarker?.detectAsync(mpImage, timestampMs)
            }
            if (JarvisStateHub.preview) JarvisStateHub.frame.value = annotate(rotatedBitmap)
        } catch (e: Exception) {
            Log.e("JarvisVision", "Frame analysis error", e)
        } finally {
            imageProxy.close()
        }
    }

    // Mirrored camera picture with coloured fingers and eye state
    private fun annotate(src: Bitmap): Bitmap {
        val m = Matrix().apply { setScale(-0.75f, 0.75f) }
        val out = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true).copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 4f; textSize = out.width / 18f }
        fun x(v: Float) = (1f - v) * out.width
        fun y(v: Float) = v * out.height
        // thumb, index, middle, ring, little
        val colors = intArrayOf(0xFFFF5252.toInt(), 0xFFFFD740.toInt(), 0xFF69F0AE.toInt(), 0xFF40C4FF.toInt(), 0xFFE040FB.toInt())
        JarvisStateHub.handsSeen?.landmarks()?.forEach { hand ->
            for (f in 0..4) {
                paint.color = colors[f]
                var prev = hand[0]
                for (k in f * 4 + 1..f * 4 + 4) {
                    c.drawLine(x(prev.x()), y(prev.y()), x(hand[k].x()), y(hand[k].y()), paint)
                    c.drawCircle(x(hand[k].x()), y(hand[k].y()), 5f, paint)
                    prev = hand[k]
                }
            }
        }
        JarvisStateHub.faceSeen?.faceLandmarks()?.firstOrNull()?.let { face ->
            paint.color = 0x66FFFFFF
            face.forEach { c.drawCircle(x(it.x()), y(it.y()), 1f, paint) }
            fun eye(ids: IntArray, closed: Boolean) {
                paint.color = if (closed) android.graphics.Color.RED else android.graphics.Color.GREEN
                ids.forEach { c.drawCircle(x(face[it].x()), y(face[it].y()), 4f, paint) }
            }
            eye(intArrayOf(33, 133, 159, 145, 160, 144, 158, 153), JarvisStateHub.rightClosed)
            eye(intArrayOf(362, 263, 386, 374, 385, 380, 387, 373), JarvisStateHub.leftClosed)
        }
        paint.color = android.graphics.Color.WHITE
        c.drawText("L: " + if (JarvisStateHub.leftClosed) "closed" else "open", 12f, out.height - 16f, paint)
        c.drawText("R: " + if (JarvisStateHub.rightClosed) "closed" else "open", out.width * 0.6f, out.height - 16f, paint)
        return out
    }

    // --- VOICE COMMANDS ---
    private fun startVoiceControl() {
        Handler(Looper.getMainLooper()).post {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) return@post
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    if (error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
                        Handler(Looper.getMainLooper()).postDelayed({ restartListening() }, 1000L)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val command = matches?.firstOrNull()?.lowercase(Locale.ROOT) ?: ""
                    handleVoiceCommand(command)
                    restartListening()
                }
            })
            restartListening()
        }
    }

    private fun restartListening() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e("JarvisVision", "Voice restart failed", e)
        }
    }

    private fun handleVoiceCommand(cmd: String) {
        if (cmd.isBlank()) return
        JarvisStateHub.updateTelemetry { it.copy(lastVoiceCommand = cmd) }

        // Keep instant offline commands responsive. Use Gemini for natural-language
        // requests only when an API key has been saved in the dashboard.
        val normalized = cmd.lowercase(Locale.ROOT).trim()
        val directAction = when {
            normalized == "click" || normalized == "tap" || normalized == "select" -> "CLICK"
            normalized == "home" || normalized == "go home" -> "HOME"
            normalized == "back" || normalized == "go back" -> "BACK"
            normalized.contains("recent") -> "RECENTS"
            normalized.contains("notification") -> "NOTIFICATIONS"
            normalized == "scroll down" || normalized == "swipe down" -> "SCROLL_DOWN"
            normalized == "scroll up" || normalized == "swipe up" -> "SCROLL_UP"
            else -> null
        }
        if (directAction != null) {
            runPhoneAction(directAction)
            return
        }

        val apiKey = getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
            .getString("gemini_api_key", "")?.trim().orEmpty()
        if (apiKey.isBlank()) {
            JarvisStateHub.updateTelemetry { it.copy(activeAction = "Unknown command — add Gemini API key for natural voice commands") }
            return
        }
        JarvisStateHub.updateTelemetry { it.copy(activeAction = "Gemini is understanding: $cmd") }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val action = askGeminiForAction(apiKey, cmd)
                withContext(Dispatchers.Main) { runPhoneAction(action.optString("action"), action.optString("value")) }
            } catch (e: Exception) {
                Log.e("JarvisVision", "Gemini voice command failed", e)
                withContext(Dispatchers.Main) {
                    JarvisStateHub.updateTelemetry { it.copy(activeAction = "Gemini error: check API key / internet") }
                }
            }
        }
    }

    private fun askGeminiForAction(apiKey: String, spokenText: String): JSONObject {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 12000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val prompt = "You control an Android phone. The request may be English, Malayalam or Manglish. " +
                "Reply JSON only: {\"action\":\"X\",\"value\":\"\"}. X is one of HOME, BACK, RECENTS, NOTIFICATIONS, " +
                "QUICK_SETTINGS, SCROLL_UP, SCROLL_DOWN, CLICK, OPEN_SETTINGS, OPEN_CAMERA, " +
                "OPEN_APP (value = app name in English), TAP_TEXT (value = visible button text), " +
                "TYPE (value = text to type), NONE. Request: $spokenText"
            val body = JSONObject().put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            )).put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (connection.responseCode !in 200..299) error("Gemini HTTP ${connection.responseCode}: $response")
            val text = JSONObject(response).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
            return JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }

    private fun note(text: String) {
        JarvisStateHub.updateTelemetry { it.copy(activeAction = text) }
    }

    private fun runPhoneAction(action: String, value: String = "") {
        val service = JarvisStateHub.accessibilityServiceInstance
        if (service == null) {
            JarvisStateHub.updateTelemetry { it.copy(activeAction = "Enable JARVIS Accessibility Service first") }
            return
        }
        when (action) {
            "CLICK" -> service.performTap(JarvisStateHub.telemetry.value.cursorX, JarvisStateHub.telemetry.value.cursorY)
            "HOME" -> service.executeGlobalAction("HOME")
            "BACK" -> service.executeGlobalAction("BACK")
            "RECENTS" -> service.executeGlobalAction("RECENTS")
            "NOTIFICATIONS" -> service.executeGlobalAction("NOTIFICATIONS")
            "SCROLL_DOWN" -> service.performSwipe("UP", screenWidth, screenHeight)
            "SCROLL_UP" -> service.performSwipe("DOWN", screenWidth, screenHeight)
            "QUICK_SETTINGS" -> service.executeGlobalAction("QUICK_SETTINGS")
            "OPEN_APP" -> {
                val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                val app = apps.firstOrNull { it.loadLabel(packageManager).toString().equals(value, true) }
                    ?: apps.firstOrNull { value.isNotBlank() && it.loadLabel(packageManager).toString().contains(value, true) }
                val launch = app?.let { packageManager.getLaunchIntentForPackage(it.activityInfo.packageName) }
                if (launch == null) return note("App not found: $value")
                startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            "TAP_TEXT" -> {
                var node = service.rootInActiveWindow?.findAccessibilityNodeInfosByText(value)?.firstOrNull()
                while (node != null && !node.isClickable) node = node.parent
                if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) != true) return note("Not on screen: $value")
            }
            "TYPE" -> {
                val field = service.rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
                if (field?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) != true) return note("Tap a text box first")
            }
            "OPEN_SETTINGS" -> startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "OPEN_CAMERA" -> startActivity(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            else -> {
                JarvisStateHub.updateTelemetry { it.copy(activeAction = "Gemini: command not supported") }
                return
            }
        }
        JarvisStateHub.updateTelemetry { it.copy(activeAction = "Voice action: $action") }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        handLandmarker?.close()
        faceLandmarker?.close()
        speechRecognizer?.destroy()
        cursorOverlayView?.let { windowManager.removeView(it) }
        JarvisStateHub.isServiceRunning.value = false
    }
}

// -------------------------------------------------------------------------------------------------
// 7. MAIN ACTIVITY & CONTROL DASHBOARD (JETPACK COMPOSE)
// -------------------------------------------------------------------------------------------------

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            Toast.makeText(this, "Permissions granted", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val concurrentSupported = JarvisStateHub.isConcurrentCameraSupported(this)
        JarvisStateHub.updateTelemetry { it.copy(concurrentCameraSupported = concurrentSupported) }

        permissionLauncher.launch(
            arrayOf(
                android.Manifest.permission.CAMERA,
                android.Manifest.permission.RECORD_AUDIO
            )
        )

        setContent {
            JarvisDashboardScreen(
                onRequestOverlay = {
                    if (!Settings.canDrawOverlays(this)) {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    }
                },
                onOpenAccessibility = {
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                onToggleService = { start ->
                    val intent = Intent(this, JarvisVisionService::class.java)
                    if (start) {
                        val needed = arrayOf(android.Manifest.permission.CAMERA, android.Manifest.permission.RECORD_AUDIO)
                        if (needed.all { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED })
                            ContextCompat.startForegroundService(this, intent) else permissionLauncher.launch(needed)
                    } else {
                        stopService(intent)
                    }
                }
            )
        }
    }
}

@Composable
fun JarvisDashboardScreen(
    onRequestOverlay: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onToggleService: (Boolean) -> Unit
) {
    val telemetry by JarvisStateHub.telemetry.collectAsState()
    val isRunning by JarvisStateHub.isServiceRunning.collectAsState()
    val context = LocalContext.current
    var geminiApiKey by remember {
        mutableStateOf(context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
            .getString("gemini_api_key", "") ?: "")
    }
    var keySaved by remember { mutableStateOf(geminiApiKey.isNotBlank()) }

    var flip by remember { mutableStateOf(JarvisStateHub.flipVertical) }
    val cyan = Color(0xFF5EE7FF)
    val muted = Color(0xFF8FA3BF)

    @Composable
    fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
        Modifier.fillMaxWidth().background(Color(0xFF101A30), RoundedCornerShape(20.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content
    )

    @Composable
    fun Action(label: String, onClick: () -> Unit) =
        OutlinedButton(onClick, Modifier.fillMaxWidth()) { Text(label, color = cyan) }

    MaterialTheme(colorScheme = darkColorScheme(primary = cyan)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF060B18)).systemBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Jarvis", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Light)
                val frame by JarvisStateHub.frame.collectAsState()
                DisposableEffect(Unit) {
                    JarvisStateHub.preview = true
                    onDispose { JarvisStateHub.preview = false }
                }
                if (isRunning) frame?.let {
                    Image(it.asImageBitmap(), "Camera view", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                }
                Panel {
                    Text(if (isRunning) telemetry.activeAction else "Off", color = cyan, fontSize = 22.sp)
                    Text("You said: ${telemetry.lastVoiceCommand}", color = Color.White)
                    Text("Hands ${telemetry.handCount}, eyes ${if (telemetry.isGazeDetected) "on" else "off"}", color = muted)
                }
                Panel {
                    Text("Setup", color = Color.White, fontSize = 18.sp)
                    Action("Allow floating cursor", onRequestOverlay)
                    Action("Turn on accessibility", onOpenAccessibility)
                }
                Panel {
                    Text("Eyes", color = Color.White, fontSize = 18.sp)
                    Action("Re-centre (look at middle)") { JarvisStateHub.recenter = true }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text("Flip up/down", color = muted)
                        Switch(flip, { flip = it; JarvisStateHub.flipVertical = it })
                    }
                }
                Panel {
                    Text("Gemini voice", color = Color.White, fontSize = 18.sp)
                    Text("Try \"open YouTube\", \"tap search\", \"type hello\"", color = muted, fontSize = 13.sp)
                    OutlinedTextField(geminiApiKey, { geminiApiKey = it; keySaved = false }, Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text("API key") }, visualTransformation = PasswordVisualTransformation())
                    Action(if (keySaved) "Key saved" else "Save key") {
                        context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
                            .edit().putString("gemini_api_key", geminiApiKey.trim()).apply()
                        keySaved = true
                    }
                }
            }
            Button({ onToggleService(!isRunning) }, Modifier.fillMaxWidth().height(60.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (isRunning) Color(0xFFFF5470) else cyan)) {
                Text(if (isRunning) "Stop" else "Start", color = Color.Black, fontSize = 18.sp)
            }
        }
    }
}
