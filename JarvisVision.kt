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
import android.speech.tts.TextToSpeech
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
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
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
    @Volatile var stranger = false
    @Volatile var paused = false
    @Volatile var keyboard = false
    val speaking = MutableStateFlow(false)
    @Volatile var calibrating = false
    @Volatile var micOn = false
    @Volatile var calibText = ""
    @Volatile var preview = false
    @Volatile var leftClosed = false
    @Volatile var rightClosed = false
    @Volatile var faceSeen: FaceLandmarkerResult? = null
    @Volatile var handsSeen: HandLandmarkerResult? = null
    val frame = MutableStateFlow<Bitmap?>(null)
    var cursor: View? = null
    var vrWindow: View? = null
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
    private val onActionText: (String) -> Unit,
    private val prefs: android.content.SharedPreferences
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
    private var step = 0
    private var stepStart = 0L
    private var n = 0
    private val calX = FloatArray(5)
    private val calY = FloatArray(5)
    private var frames = 0
    private var anchorX = 0f
    private var anchorY = 0f
    private var anchorStart = 0L
    private var clicked = false
    private val owner = FloatArray(10)
    private var strangers = 0
    private val feat = FloatArray(4)
    private val samples = mutableListOf<FloatArray>()
    private val mean = FloatArray(8)
    private val scale = FloatArray(8) { 1f }
    private var weightX = FloatArray(8)
    private var weightY = FloatArray(8)
    private val points = (0..9).flatMap { row ->
        (0..4).map { col -> (0.08f + 0.21f * (if (row % 2 == 0) col else 4 - col)) to (0.06f + 0.098f * row) }
    }

    private fun terms(f: FloatArray) =
        floatArrayOf(1f, f[0], f[1], f[2], f[3], f[0] * f[0], f[1] * f[1], f[0] * f[1])

    private fun expand(f: FloatArray): FloatArray {
        val t = terms(f)
        return FloatArray(8) { if (it == 0) 1f else (t[it] - mean[it]) / scale[it] }
    }

    private fun save() {
        fun j(a: FloatArray) = a.joinToString(",")
        prefs.edit().putString("wx", j(weightX)).putString("wy", j(weightY)).putString("mean", j(mean))
            .putString("scale", j(scale)).putString("owner", j(owner))
            .putString("eyes", j(floatArrayOf(sumL / frames, sumR / frames))).apply()
    }

    private fun load() {
        fun r(k: String, size: Int) = prefs.getString(k, null)?.split(",")
            ?.mapNotNull { it.toFloatOrNull() }?.toFloatArray()?.takeIf { it.size == size }
        val wx = r("wx", 8) ?: return
        val wy = r("wy", 8) ?: return
        val m = r("mean", 8) ?: return
        val sc = r("scale", 8) ?: return
        val o = r("owner", 10) ?: return
        val e = r("eyes", 2) ?: return
        weightX = wx; weightY = wy
        m.copyInto(mean); sc.copyInto(scale); o.copyInto(owner)
        sumL = e[0]; sumR = e[1]; frames = 1; step = points.size
    }

    // Ridge regression from eye and head features to screen position
    private fun train() {
        val all = samples.map { terms(it) }
        for (i in 1..7) {
            mean[i] = all.map { it[i] }.average().toFloat()
            scale[i] = max(0.0001f, kotlin.math.sqrt(all.map { (it[i] - mean[i]) * (it[i] - mean[i]) }.average()).toFloat())
        }
        fun solve(target: Int): FloatArray {
            val m = Array(8) { DoubleArray(9) }
            for (sample in samples) {
                val r = expand(sample)
                for (i in 0..7) {
                    for (j in 0..7) m[i][j] += (r[i] * r[j]).toDouble()
                    m[i][8] += (r[i] * sample[target]).toDouble()
                }
            }
            for (i in 1..7) m[i][i] += if (i < 5) 1.0 else 8.0
            for (col in 0..7) for (other in 0..7) if (other != col) {
                val factor = m[other][col] / m[col][col]
                for (j in col..8) m[other][j] -= factor * m[col][j]
            }
            return FloatArray(8) { (m[it][8] / m[it][it]).toFloat() }
        }
        weightX = solve(4)
        weightY = solve(5)
    }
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

    init { load() }

    /**
     * Processes MediaPipe HandLandmarkerResult (up to 2 hands).
     */
    fun processHands(result: HandLandmarkerResult, mirrorX: Boolean) {
        val hands = result.landmarks()
        val now = System.currentTimeMillis()

        if (hands.isEmpty() || JarvisStateHub.stranger || JarvisStateHub.paused || JarvisStateHub.calibrating) {
            lastWristX = 0f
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
            JarvisStateHub.stranger = false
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

        val yaw = (lm[1].x() - (lm[33].x() + lm[263].x()) / 2f) / max(0.001f, abs(lm[263].x() - lm[33].x()))
        val now = System.currentTimeMillis()
        val raw = floatArrayOf(h, v, yaw, pitch)
        for (i in 0..3) feat[i] += (raw[i] - feat[i]) * 0.5f
        val view = JarvisStateHub.cursor as? AirCursorOverlayView
        fun d(a: Int, b: Int): Float {
            val x = (lm[a].x() - lm[b].x()) * 0.75f
            val y = lm[a].y() - lm[b].y()
            val z = (lm[a].z() - lm[b].z()) * 0.75f
            return kotlin.math.sqrt(x * x + y * y + z * z)
        }
        val base = max(0.001f, d(33, 263))
        val shape = floatArrayOf(d(10, 152) / base, d(168, 1) / base, d(98, 327) / base, d(1, 152) / base, d(234, 454) / base,
            d(127, 356) / base, d(10, 168) / base, d(168, 152) / base, d(33, 133) / base, d(362, 263) / base)

        if (JarvisStateHub.recenter) {
            step = 0; stepStart = 0L; frames = 0; sumL = 0f; sumR = 0f; samples.clear(); owner.fill(0f)
            JarvisStateHub.recenter = false
        }
        if (step < points.size) {
            val tx = screenWidth * points[step].first
            val ty = screenHeight * points[step].second
            if (stepStart == 0L) { stepStart = now; n = 0 }
            JarvisStateHub.calibrating = true
            JarvisStateHub.calibText = "Dot-ൽ നോക്കൂ  ${step + 1}/${points.size}"
            view?.updateState(tx, ty, false, n / 8f)
            if (now - stepStart > 650L && openL > 0.15f && openR > 0.15f) {
                samples.add(floatArrayOf(raw[0], raw[1], raw[2], raw[3], tx, ty))
                sumL += openL; sumR += openR; frames++; n++
                for (i in 0..9) owner[i] += shape[i]
                if (n == 8) {
                    step++; stepStart = 0L
                    if (step == points.size) {
                        train()
                        for (i in 0..9) owner[i] /= frames.toFloat()
                        save()
                        curX = screenWidth / 2f; curY = screenHeight / 2f
                        JarvisStateHub.calibrating = false
                        onActionText("Ready")
                    }
                }
            }
            return
        }

        var difference = 0f
        for (i in 0..9) difference += abs(shape[i] - owner[i]) / max(0.001f, owner[i]) / 10f
        strangers = if (difference > 0.12f) strangers + 1 else 0
        JarvisStateHub.stranger = strangers > 8
        if (JarvisStateHub.stranger) { onActionText("Face not matched"); return }

        val closedL = openL < sumL / frames * 0.55f
        val closedR = openR < sumR / frames * 0.55f
        JarvisStateHub.leftClosed = closedL
        JarvisStateHub.rightClosed = closedR
        JarvisStateHub.updateTelemetry { it.copy(isGazeDetected = true) }

        if (closedL || closedR) {
            anchorStart = now
            if (closeStart == 0L) { closeStart = now; both = 0; onlyL = 0; onlyR = 0 }
            if (closedL && closedR) both++ else if (closedL) onlyL++ else onlyR++
            return // cursor stays still while an eye is closed
        }
        if (closeStart != 0L) {
            val held = now - closeStart
            closeStart = 0L
            // Natural blinks are shorter than 0.35 s and are ignored
            if (held in 2500L..6000L && both >= onlyL && both >= onlyR) {
                JarvisStateHub.paused = !JarvisStateHub.paused
                onActionText(if (JarvisStateHub.paused) "Paused" else "Resumed")
            } else if (!JarvisStateHub.paused && held in 350L..2000L) {
                val service = JarvisStateHub.accessibilityServiceInstance
                if (both >= onlyL && both >= onlyR) {
                    val t = JarvisStateHub.telemetry.value
                    if (t.isHandDetected && JarvisStateHub.controlMode != ControlMode.GAZE_ONLY) onPinchClick(t.cursorX, t.cursorY)
                    else onPinchClick(curX, curY)
                    onActionText("Click")
                } else if (onlyL > onlyR) {
                    service?.executeGlobalAction("BACK"); onActionText("Left wink: Back")
                } else {
                    service?.swipeForward(screenWidth, screenHeight); onActionText("Right wink: Swipe left")
                }
            }
            return
        }

        if (JarvisStateHub.paused) { anchorStart = now; return }
        if (JarvisStateHub.controlMode == ControlMode.HAND_ONLY ||
            (JarvisStateHub.controlMode == ControlMode.HYBRID && JarvisStateHub.telemetry.value.isHandDetected)) return

        val row = expand(feat)
        var targetX = 0f
        var targetY = 0f
        for (i in row.indices) { targetX += row[i] * weightX[i]; targetY += row[i] * weightY[i] }
        targetX = targetX.coerceIn(0f, screenWidth.toFloat())
        targetY = targetY.coerceIn(0f, screenHeight.toFloat())
        // Very steady while you fix on a spot, quick for big jumps
        val dist = kotlin.math.hypot(targetX - curX, targetY - curY)
        val k = if (dist < screenWidth * 0.05f) 0.04f else (dist / (screenWidth * 0.8f)).coerceIn(0.1f, 0.6f)
        curX += (targetX - curX) * k
        curY += (targetY - curY) * k
        onCursorMove(curX, curY, false)

        // Dwell: keep looking at one spot to click it
        if (kotlin.math.hypot(curX - anchorX, curY - anchorY) > screenWidth * 0.08f) {
            anchorX = curX; anchorY = curY; anchorStart = now; clicked = false
        }
        if (clicked && now - anchorStart > 2200L && menuIndex(curX, curY, screenWidth, screenHeight) in 3..4 ||
            clicked && now - anchorStart > 2200L && JarvisStateHub.keyboard && keyAt(curX, curY, screenWidth, screenHeight) >= 0) {
            clicked = false; anchorStart = now
        }
        val inEdge = curY < screenHeight * 0.07f || curY > screenHeight * 0.93f
        val progress = if (clicked || inEdge) 0f else ((now - anchorStart - 300L) / 1200f).coerceIn(0f, 1f)
        view?.updateState(curX, curY, false, progress)
        if (progress >= 1f) { clicked = true; onPinchClick(anchorX, anchorY); onActionText("Click") }

        // Hold the cursor at the top or bottom edge to scroll
        val edge = if (curY < screenHeight * 0.07f) "DOWN" else if (curY > screenHeight * 0.93f) "UP" else ""
        if (edge.isEmpty()) edgeStart = now
        else if (now - edgeStart > 700L) {
            JarvisStateHub.accessibilityServiceInstance?.performSwipe(edge, screenWidth, screenHeight)
            onActionText("Edge scroll")
            edgeStart = now
        }
    }
}

// -------------------------------------------------------------------------------------------------
// 4. FLOATING OVERLAY AIR CURSOR (WINDOW MANAGER)
// -------------------------------------------------------------------------------------------------

const val KEYS = "abcdefghijklmnopqrstuvwxyz .⌫✕"

fun keyAt(x: Float, y: Float, w: Int, h: Int): Int {
    if (x < 0f || x >= w * 0.8f || y < h * 0.45f || y >= h * 0.87f) return -1
    return ((y - h * 0.45f) / (h * 0.07f)).toInt().coerceIn(0, 5) * 5 + (x / (w * 0.16f)).toInt().coerceIn(0, 4)
}

// Which side-menu button is at this point, or -1
fun menuIndex(x: Float, y: Float, w: Int, h: Int): Int {
    if (x < w * 0.83f || y < h * 0.2f || y >= h * 0.9f) return -1
    return ((y / h - 0.2f) / 0.1f).toInt().coerceIn(0, 6)
}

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

    private var tapAt = 0L
    private var tapX = 0f
    private var tapY = 0f

    fun ripple(x: Float, y: Float) {
        tapX = x; tapY = y; tapAt = System.currentTimeMillis()
        postInvalidate()
    }

    fun updateState(x: Float, y: Float, pinching: Boolean, dwell: Float) {
        cx = x
        cy = y
        isPinching = pinching
        dwellProgress = dwell
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        // draw in real screen coordinates, so dots and taps line up
        val offset = IntArray(2)
        getLocationOnScreen(offset)
        canvas.translate(-offset[0].toFloat(), -offset[1].toFloat())
        if (JarvisStateHub.calibrating) {
            canvas.drawColor(0xEE000000.toInt())
            val dot = Paint(Paint.ANTI_ALIAS_FLAG)
            dot.color = 0xFF00E5FF.toInt()
            canvas.drawCircle(cx, cy, 14 * d * (1.6f - dwellProgress), dot)
            dot.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(cx, cy, 3 * d, dot)
            dot.textAlign = Paint.Align.CENTER
            dot.textSize = 16 * d
            canvas.drawText(JarvisStateHub.calibText, resources.displayMetrics.widthPixels / 2f,
                resources.displayMetrics.heightPixels * 0.4f, dot)
            return
        }
        val menu = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 11 * d; isFakeBoldText = true }
        val w = resources.displayMetrics.widthPixels.toFloat()
        val h = resources.displayMetrics.heightPixels.toFloat()
        val hover = menuIndex(cx, cy, w.toInt(), h.toInt())
        listOf("BACK", "HOME", "SHOT", "UP", "DOWN", "MIC", "KEYS").forEachIndexed { i, label ->
            val y = h * (0.25f + 0.1f * i)
            val on = i == hover || (i == 5 && JarvisStateHub.micOn)
            menu.color = if (on) 0xFF00B8D4.toInt() else 0x990B1224.toInt()
            canvas.drawCircle(w * 0.91f, y, if (i == hover) 30 * d else 25 * d, menu)
            menu.color = 0xFFFFFFFF.toInt()
            canvas.drawText(label, w * 0.91f, y + 4 * d, menu)
        }
        val key = if (JarvisStateHub.keyboard) keyAt(cx, cy, w.toInt(), h.toInt()) else -1
        if (JarvisStateHub.keyboard) KEYS.forEachIndexed { i, c ->
            val left = (i % 5) * w * 0.16f
            val top = h * (0.45f + 0.07f * (i / 5))
            val grow = if (i == key) 4 * d else -3 * d
            val box = RectF(left - grow, top - grow, left + w * 0.16f + grow, top + h * 0.07f + grow)
            menu.color = if (i == key) 0xFF00838F.toInt() else 0xEE0B1224.toInt()
            canvas.drawRoundRect(box, 14 * d, 14 * d, menu)
            menu.color = 0xFFFFFFFF.toInt(); menu.textSize = 22 * d
            canvas.drawText(if (c == ' ') "␣" else c.toString(), box.centerX(), box.centerY() + 8 * d, menu)
            if (i == key) {
                val r = minOf(box.width(), box.height()) * 0.48f
                val ring = RectF(box.centerX() - r, box.centerY() - r, box.centerX() + r, box.centerY() + r)
                canvas.drawArc(ring, -90f, 360f * dwellProgress, false, dwellPaint)
            }
        }
        val arrow = Path().apply {
            moveTo(cx, cy); lineTo(cx, cy + 24 * d); lineTo(cx + 6 * d, cy + 18.5f * d)
            lineTo(cx + 10 * d, cy + 27 * d); lineTo(cx + 14.5f * d, cy + 25 * d)
            lineTo(cx + 10.5f * d, cy + 17 * d); lineTo(cx + 18 * d, cy + 17 * d); close()
        }
        cursorPaint.color = if (isPinching) 0xFF2979FF.toInt() else 0xFFFFFFFF.toInt()
        cursorPaint.setShadowLayer(4 * d, 0f, 2 * d, 0x80000000.toInt())
        ringPaint.color = 0xFF111111.toInt()
        ringPaint.strokeWidth = 1.5f * d
        ringPaint.strokeJoin = Paint.Join.ROUND
        if (key < 0) {
            canvas.drawPath(arrow, cursorPaint)
            canvas.drawPath(arrow, ringPaint)
        }
        val age = (System.currentTimeMillis() - tapAt) / 450f
        if (age < 1f) {
            val wave = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
            for (k in 0..2) {
                val t = (age - k * 0.15f).coerceAtLeast(0f)
                wave.strokeWidth = 3 * d * (1f - t)
                wave.color = android.graphics.Color.argb((255 * (1f - age)).toInt(), 0, 229, 255)
                canvas.drawCircle(tapX, tapY, 50 * d * t, wave)
            }
            postInvalidateOnAnimation()
        }
        if (key < 0 && dwellProgress > 0.05f) {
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
                path.moveTo(centerX, centerY * 1.45f)
                path.lineTo(centerX, centerY * 0.55f)
            }
            "DOWN" -> {
                path.moveTo(centerX, centerY * 0.55f)
                path.lineTo(centerX, centerY * 1.45f)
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
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300))
            .build()
        if (!dispatchGesture(gesture, null, null))
            JarvisStateHub.updateTelemetry { it.copy(activeAction = "Scroll blocked: turn accessibility off and on") }
    }

    fun swipeForward(w: Int, h: Int) {
        val path = Path().apply { moveTo(w * 0.85f, h / 2f); lineTo(w * 0.15f, h / 2f) }
        dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 250)).build(), null, null)
    }

    fun executeGlobalAction(action: String) {
        when (action) {
            "HOME" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "SCREENSHOT" -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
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
        tts = TextToSpeech(this) {}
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
        params.alpha = 0.8f
        cursorOverlayView = AirCursorOverlayView(this)
        windowManager.addView(cursorOverlayView, params)
        JarvisStateHub.cursor = cursorOverlayView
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
                cursorOverlayView?.ripple(x, y)
                val service = JarvisStateHub.accessibilityServiceInstance
                val key = if (JarvisStateHub.keyboard) keyAt(x, y, screenWidth, screenHeight) else -1
                if (key >= 0) typeKey(KEYS[key])
                else when (menuIndex(x, y, screenWidth, screenHeight)) {
                    6 -> JarvisStateHub.keyboard = !JarvisStateHub.keyboard
                    0 -> service?.executeGlobalAction("BACK")
                    1 -> service?.executeGlobalAction("HOME")
                    2 -> service?.executeGlobalAction("SCREENSHOT")
                    3 -> service?.performSwipe("DOWN", screenWidth, screenHeight)
                    4 -> service?.performSwipe("UP", screenWidth, screenHeight)
                    5 -> Handler(Looper.getMainLooper()).post {
                        JarvisStateHub.micOn = !JarvisStateHub.micOn
                        speechRecognizer?.cancel()
                        later(500L)
                    }
                    else -> service?.performTap(x, y)
                }
                Unit
            },
            onSwipe = { dir ->
                JarvisStateHub.accessibilityServiceInstance?.performSwipe(dir, screenWidth, screenHeight)
            },
            onTwoHandAction = { action ->
                JarvisStateHub.accessibilityServiceInstance?.executeGlobalAction(action)
            },
            onActionText = { text ->
                JarvisStateHub.updateTelemetry { it.copy(activeAction = text) }
            },
            prefs = getSharedPreferences("jarvis_calibration", Context.MODE_PRIVATE)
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

    private var frameNo = 0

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
            frameNo++
            val handVisible = JarvisStateHub.telemetry.value.isHandDetected
            if (handVisible || frameNo % 4 == 0) handLandmarker?.detectAsync(mpImage, timestampMs)

            // Run Dual-Eye Gaze Estimation (Front Camera only)
            if (JarvisStateHub.cameraMode != CameraMode.REAR_HANDS_ONLY && (!handVisible || frameNo % 3 == 0)) {
                faceLandmarker?.detectAsync(mpImage, timestampMs)
            }
            if (JarvisStateHub.preview && frameNo % 3 == 0) JarvisStateHub.frame.value = annotate(rotatedBitmap)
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
            // nearer joints (negative z) are drawn bigger
            fun size(k: Int) = (1f - hand[k].z() * 4f).coerceIn(0.6f, 1.8f)
            fun bone(a: Int, b: Int, color: Int) {
                val w = 13f * (size(a) + size(b)) / 2f
                paint.strokeCap = Paint.Cap.ROUND
                fun line(col: Int, width: Float, dx: Float, dy: Float) {
                    paint.color = col; paint.strokeWidth = width
                    c.drawLine(x(hand[a].x()) + dx, y(hand[a].y()) + dy, x(hand[b].x()) + dx, y(hand[b].y()) + dy, paint)
                }
                line(0x66000000, w, 6f, 8f)
                line(color, w, 0f, 0f)
                line(0x99FFFFFF.toInt(), w * 0.25f, -w * 0.2f, -w * 0.2f)
            }
            fun ball(k: Int, color: Int) {
                val r = 9f * size(k); val px = x(hand[k].x()); val py = y(hand[k].y())
                paint.color = color
                paint.shader = RadialGradient(px - r / 3, py - r / 3, r * 1.4f,
                    intArrayOf(android.graphics.Color.WHITE, color, android.graphics.Color.BLACK),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(px, py, r, paint)
                paint.shader = null
            }
            val palm = 0xFFB0BEC5.toInt()
            listOf(0 to 5, 5 to 9, 9 to 13, 13 to 17, 17 to 0).forEach { bone(it.first, it.second, palm) }
            for (f in 0..4) {
                val base = f * 4 + 1
                if (f == 0) bone(0, base, colors[f])
                for (k in base until base + 3) bone(k, k + 1, colors[f])
                for (k in base..base + 3) ball(k, colors[f])
            }
            ball(0, palm)
        }
        JarvisStateHub.faceSeen?.faceLandmarks()?.firstOrNull()?.let { face ->
            paint.strokeWidth = 1.5f
            fun eye(ids: IntArray, iris: Int, closed: Boolean) {
                paint.color = if (closed) android.graphics.Color.RED else 0xFF00E5FF.toInt()
                ids.indices.forEach { i ->
                    val a = face[ids[i]]; val b = face[ids[(i + 1) % ids.size]]
                    c.drawLine(x(a.x()), y(a.y()), x(b.x()), y(b.y()), paint)
                    c.drawCircle(x(a.x()), y(a.y()), 1.5f, paint)
                }
                if (!closed && face.size > iris + 4) {
                    paint.color = 0xFF76FF03.toInt()
                    val px = x(face[iris].x()); val py = y(face[iris].y())
                    val radius = kotlin.math.hypot(x(face[iris + 1].x()) - px, y(face[iris + 1].y()) - py)
                    c.drawCircle(px, py, 1.8f, paint)
                    for (k in 0 until 16) {
                        val a = k * (Math.PI / 8)
                        c.drawCircle(px + radius * kotlin.math.cos(a).toFloat(), py + radius * kotlin.math.sin(a).toFloat(), 1.3f, paint)
                    }
                }
            }
            eye(intArrayOf(33, 160, 159, 158, 133, 153, 145, 144), 468, JarvisStateHub.rightClosed)
            eye(intArrayOf(362, 385, 386, 387, 263, 373, 374, 380), 473, JarvisStateHub.leftClosed)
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
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) return
                    if (error != SpeechRecognizer.ERROR_CLIENT) JarvisStateHub.micOn = false
                    later(1500L)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
                override fun onResults(results: Bundle?) {
                    val active = JarvisStateHub.micOn
                    JarvisStateHub.micOn = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val command = matches?.firstOrNull()?.lowercase(Locale.ROOT) ?: ""
                    if (active) handleVoiceCommand(command)
                    else if (listOf("hello jarvis", "open jarvis", "ഹലോ ജാർവിസ്").any { it in command }) {
                        packageManager.getLaunchIntentForPackage(packageName)?.let {
                            startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        speak("Yes, I am listening")
                        JarvisStateHub.micOn = true
                        later(2000L)
                        return
                    }
                    later(800L)
                }
            })
            restartListening()
        }
    }

    private val voiceHandler = Handler(Looper.getMainLooper())
    private val retry = Runnable { restartListening() }
    private var tts: TextToSpeech? = null

    private fun later(ms: Long) {
        voiceHandler.removeCallbacks(retry)
        voiceHandler.postDelayed(retry, ms)
    }

    private fun speak(text: String) {
        if (text.isBlank()) return
        tts?.language = if (text.any { it in '\u0D00'..'\u0D7F' }) Locale("ml", "IN") else Locale.US
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
        JarvisStateHub.speaking.value = true
        voiceHandler.postDelayed({ JarvisStateHub.speaking.value = false }, 800L + text.length * 70L)
    }

    private fun typeKey(c: Char) {
        if (c == '✕') { JarvisStateHub.keyboard = false; return }
        val field = JarvisStateHub.accessibilityServiceInstance?.rootInActiveWindow
            ?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return note("Tap a text box first")
        val hint = Build.VERSION.SDK_INT >= 26 && field.isShowingHintText
        val old = if (hint) "" else field.text?.toString().orEmpty()
        val new = if (c == '⌫') old.dropLast(1) else old + c
        field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,
            Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, new) })
    }

    private fun translate(c: String): String = when {
        "സ്ക്രീൻഷോട്ട്" in c -> "screenshot"
        "ഹോം" in c || c == "home po" -> "go home"
        "ബാക്ക്" in c || "പിന്നോട്ട്" in c -> "go back"
        "താഴേക്ക്" in c || c == "thazhekk" -> "scroll down"
        "മുകളിലേക്ക്" in c || c == "mukalilekk" -> "scroll up"
        else -> c
    }

    private fun restartListening() {
        voiceHandler.removeCallbacks(retry)
        if (!JarvisStateHub.micOn) {
            val wake = getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE).getBoolean("wake", false)
            val audio = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            // never listen for the wake word while a reel or song is playing
            if (!wake || audio.isMusicActive) { later(3000L); return }
        }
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
        val normalized = translate(cmd.lowercase(Locale.ROOT).trim())
        if (normalized == "keyboard" || normalized == "കീബോർഡ്") { JarvisStateHub.keyboard = !JarvisStateHub.keyboard; return }
        if (normalized.contains("screenshot")) {
            JarvisStateHub.accessibilityServiceInstance?.executeGlobalAction("SCREENSHOT")
            return
        }
        if (normalized.contains("open google") || normalized.contains("jarvis vr")) {
            Handler(Looper.getMainLooper()).post { openJarvisVr(applicationContext) }
            return
        }
        if (normalized.contains("open jarvis")) {
            packageManager.getLaunchIntentForPackage(packageName)?.let {
                startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        if (normalized.startsWith("open ")) {
            runPhoneAction("OPEN_APP", normalized.removePrefix("open ").trim())
            return
        }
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
                "TYPE (value = text to type), SAY (for questions or chat; value = a short friendly spoken reply " +
                "in the language of the request, as Jarvis), NONE. Request: $spokenText"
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
        if (action == "SAY") { note(value); speak(value); return }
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
        voiceHandler.removeCallbacksAndMessages(null)
        speechRecognizer?.destroy()
        tts?.shutdown()
        JarvisStateHub.paused = false
        JarvisStateHub.keyboard = false
        JarvisStateHub.speaking.value = false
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

    var manual by remember { mutableStateOf(false) }
    if (manual) AlertDialog(
        onDismissRequest = { manual = false },
        confirmButton = { TextButton({ manual = false }) { Text("OK") } },
        title = { Text("How to use") },
        text = {
            Text(
                "START: 50 dot-ലും നോക്കുക (ഒരു മിനിറ്റ്).\n\n" +
                "CLICK: ഒരിടത്ത് 1.5 സെക്കൻഡ് നോക്കുക, അല്ലെങ്കിൽ രണ്ട് കണ്ണും അടച്ച് തുറക്കുക.\n\n" +
                "വലതുവശത്തെ വട്ടങ്ങളിൽ നോക്കി നിൽക്കുക:\n" +
                "BACK = പിന്നോട്ട്\nHOME = ഹോം\nSHOT = screenshot\n" +
                "UP / DOWN = scroll (നോക്കി നിന്നാൽ തുടരും)\n" +
                "MIC = ഒരു command പറയാൻ\n\n" +
                "Voice: MIC അമർത്തി \"open YouTube\", \"screenshot\", \"go home\".",
                modifier = Modifier.verticalScroll(rememberScrollState())
            )
        }
    )
    val cyan = Color(0xFF5EE7FF)
    val muted = Color(0xFF8FA3BF)

    val violet = Color(0xFF8B5CF6)
    val glow = Brush.linearGradient(listOf(cyan, violet))

    @Composable
    fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF14213D), Color(0xFF0B1224))))
            .border(1.dp, Brush.linearGradient(listOf(cyan.copy(alpha = 0.5f), violet.copy(alpha = 0.15f))), RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content
    )

    @Composable
    fun Action(label: String, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) =
        Box(modifier.clip(RoundedCornerShape(16.dp)).background(Color(0x1A5EE7FF))
            .border(1.dp, cyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(14.dp), contentAlignment = Alignment.Center) {
            Text(label, color = cyan, fontWeight = FontWeight.Medium)
        }

    var vr by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf(false) }
    if (camera) {
        val frame by JarvisStateHub.frame.collectAsState()
        DisposableEffect(Unit) {
            JarvisStateHub.preview = true
            onDispose { JarvisStateHub.preview = false }
        }
        androidx.activity.compose.BackHandler { camera = false }
        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton({ camera = false }) { Text("← Back", color = cyan) }
            val picture = frame
            if (isRunning && picture != null)
                Image(picture.asImageBitmap(), "Camera view", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
            else Text("Press Start first", color = Color.White)
            Text(telemetry.activeAction, color = cyan)
        }
        return
    }

    val spin = rememberInfiniteTransition()
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)))

    if (vr) {
        val frame by JarvisStateHub.frame.collectAsState()
        DisposableEffect(Unit) {
            JarvisStateHub.preview = true
            onDispose { JarvisStateHub.preview = false }
        }
        androidx.activity.compose.BackHandler { vr = false }
        MaterialTheme(colorScheme = darkColorScheme(primary = cyan)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                val picture = frame
                if (isRunning && picture != null)
                    Image(picture.asImageBitmap(), "Live view", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    drawRect(Color(0x55001933))
                    val r = size.width * 0.42f
                    fun ring(d: Float, start: Float, sweep: Float, width: Float) {
                        for (k in 0..2) drawArc(cyan.copy(alpha = 0.6f), start + k * 120f, sweep, false,
                            topLeft = Offset(center.x - d, center.y - d),
                            size = androidx.compose.ui.geometry.Size(d * 2, d * 2), style = Stroke(width))
                    }
                    ring(r, angle, 70f, 4f)
                    ring(r * 0.88f, -angle * 2, 30f, 10f)
                    // corner brackets
                    val m = 30f; val l = 90f
                    for (x in listOf(m, size.width - m)) for (y in listOf(m, size.height - m)) {
                        drawLine(cyan, Offset(x, y), Offset(if (x == m) x + l else x - l, y), 5f)
                        drawLine(cyan, Offset(x, y), Offset(x, if (y == m) y + l else y - l), 5f)
                    }
                }
                Column(Modifier.align(Alignment.TopCenter).systemBarsPadding().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(java.text.SimpleDateFormat("hh:mm", Locale.getDefault()).format(java.util.Date()),
                        color = cyan, fontSize = 44.sp, fontWeight = FontWeight.Thin)
                    Text(if (isRunning) telemetry.activeAction else "Press START first", color = Color.White)
                }
                Row(Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Action("GOOGLE", Modifier.weight(1f)) {
                        if (android.provider.Settings.canDrawOverlays(context)) openJarvisVr(context.applicationContext)
                        else onRequestOverlay()
                    }
                    Action("YOUTUBE", Modifier.weight(1f)) {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")))
                    }
                    Action("EXIT", Modifier.weight(1f)) { vr = false }
                }
            }
        }
        return
    }

    val pulse by spin.animateFloat(0.75f, 1f,
        infiniteRepeatable(tween(1400), androidx.compose.animation.core.RepeatMode.Reverse))

    MaterialTheme(colorScheme = darkColorScheme(primary = cyan)) {
        Column(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0A1330), Color(0xFF03050D))))
                .drawBehind {
                    val y = size.height * (angle / 360f)
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, cyan.copy(alpha = 0.14f), Color.Transparent),
                        startY = y - 160f, endY = y + 160f))
                }
                .systemBarsPadding().verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("J A R V I S  v3", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Thin)

            // Reactor core: tap to start or stop
            val core = if (isRunning) cyan else Color(0xFF52607A)
            Box(Modifier.size(230.dp).clip(CircleShape).clickable { onToggleService(!isRunning) },
                contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val r = size.minDimension / 2
                    drawCircle(Brush.radialGradient(listOf(core.copy(alpha = 0.55f), Color.Transparent)), r * pulse)
                    for (k in 0 until 12) {
                        val t = Math.toRadians((angle * 2 + k * 30).toDouble())
                        val orbit = r * (0.99f - 0.05f * (k % 3))
                        drawCircle(cyan.copy(alpha = 0.25f + k / 18f), 3f + k % 3,
                            Offset(center.x + orbit * kotlin.math.cos(t).toFloat(), center.y + orbit * kotlin.math.sin(t).toFloat()))
                    }
                    fun ring(scale: Float, start: Float, sweep: Float, color: Color, width: Float) {
                        val d = r * scale
                        for (k in 0..2) drawArc(color, start + k * 120f, sweep, false,
                            topLeft = Offset(center.x - d, center.y - d),
                            size = androidx.compose.ui.geometry.Size(d * 2, d * 2), style = Stroke(width))
                    }
                    val a = if (isRunning) angle else 0f
                    ring(0.93f, a, 80f, core, 6f)
                    ring(0.80f, -a * 2, 45f, violet, 10f)
                    ring(0.66f, a * 3, 100f, core.copy(alpha = 0.6f), 3f)
                    drawCircle(core, r * 0.52f, style = Stroke(4f))
                }
                val talking by JarvisStateHub.speaking.collectAsState()
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val blink = if (angle % 180f < 6f) 2f else 16f
                    for (side in listOf(-1f, 1f)) drawOval(cyan,
                        Offset(center.x + side * size.width * 0.13f - 14f, center.y - size.height * 0.19f),
                        androidx.compose.ui.geometry.Size(28f, blink))
                    val open = if (talking) 6f + 26f * abs(kotlin.math.sin(Math.toRadians(angle * 36.0))).toFloat() else 4f
                    drawOval(cyan, Offset(center.x - 40f, center.y + size.height * 0.17f - open / 2),
                        androidx.compose.ui.geometry.Size(80f, open))
                }
                Text(if (isRunning) "STOP" else "START", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }

            Text(if (isRunning) telemetry.activeAction else "Tap the core", color = cyan, fontSize = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Action("✋ ${telemetry.handCount}", Modifier.weight(1f)) {}
                Action(if (telemetry.isGazeDetected) "👁 ON" else "👁 OFF", Modifier.weight(1f)) {}
            }
            Text("🎙 ${telemetry.lastVoiceCommand}", color = muted)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Action("📷 Camera", Modifier.weight(1f)) { camera = true }
                Action("🥽 Jarvis VR", Modifier.weight(1f)) { vr = true }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Action("🎯 Calibrate", Modifier.weight(1f)) { JarvisStateHub.recenter = true }
                Action("📖 How to use", Modifier.weight(1f)) { manual = true }
            }
            Panel {
                Text("SETUP", color = muted, fontSize = 12.sp)
                Action("Allow floating cursor", onClick = onRequestOverlay)
                Action("Turn on accessibility", onClick = onOpenAccessibility)
            }
            var wake by remember { mutableStateOf(context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE).getBoolean("wake", false)) }
            Action(if (wake) "👂 Hello Jarvis: ON" else "👂 Hello Jarvis: OFF") {
                wake = !wake
                context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE).edit().putBoolean("wake", wake).apply()
            }
            Panel {
                Text("GEMINI VOICE", color = muted, fontSize = 12.sp)
                OutlinedTextField(geminiApiKey, { geminiApiKey = it; keySaved = false }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("API key") }, visualTransformation = PasswordVisualTransformation())
                Action(if (keySaved) "✓ Key saved" else "Save key") {
                    context.getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
                        .edit().putString("gemini_api_key", geminiApiKey.trim()).apply()
                    keySaved = true
                }
            }
        }
    }
}

fun openJarvisVr(ctx: Context) {
    if (!android.provider.Settings.canDrawOverlays(ctx) || JarvisStateHub.vrWindow != null) return
    val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    val m = ctx.resources.displayMetrics
    val params = WindowManager.LayoutParams(
        (m.widthPixels * 0.9f).toInt(), (m.heightPixels * 0.55f).toInt(),
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        android.graphics.PixelFormat.TRANSLUCENT
    )
    val box = android.widget.LinearLayout(ctx).apply {
        orientation = android.widget.LinearLayout.VERTICAL
        setBackgroundColor(0xFF101A30.toInt())
    }
    val web = android.webkit.WebView(ctx).apply {
        webViewClient = android.webkit.WebViewClient()
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        loadUrl("https://www.google.com")
    }
    val bar = android.widget.TextView(ctx).apply {
        text = "  JARVIS VR  (drag)                    ✕  "
        setTextColor(0xFF5EE7FF.toInt()); textSize = 17f
        setPadding(16, 28, 16, 28)
    }
    var startX = 0f; var startY = 0f; var fromX = 0; var fromY = 0
    bar.setOnTouchListener { v, e ->
        when (e.action) {
            android.view.MotionEvent.ACTION_DOWN -> { startX = e.rawX; startY = e.rawY; fromX = params.x; fromY = params.y }
            android.view.MotionEvent.ACTION_MOVE -> {
                params.x = fromX + (e.rawX - startX).toInt(); params.y = fromY + (e.rawY - startY).toInt()
                wm.updateViewLayout(box, params)
            }
            android.view.MotionEvent.ACTION_UP -> if (e.x > v.width * 0.75f && kotlin.math.abs(e.rawX - startX) < 20f) {
                wm.removeView(box); web.destroy(); JarvisStateHub.vrWindow = null
            }
        }
        true
    }
    box.addView(bar)
    box.addView(web, android.widget.LinearLayout.LayoutParams(-1, -1))
    wm.addView(box, params)
    JarvisStateHub.vrWindow = box
    // keep the cursor on top of the new window
    JarvisStateHub.cursor?.let { if (it.isAttachedToWindow) { val lp = it.layoutParams; wm.removeViewImmediate(it); wm.addView(it, lp) } }
}
