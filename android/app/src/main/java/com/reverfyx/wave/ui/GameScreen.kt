package com.reverfyx.wave.ui

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.oracle.dalvik.VMLauncher
import com.reverfyx.wave.WaveViewModel
import com.reverfyx.wave.core.UiState
import com.reverfyx.wave.core.WaveCore
import net.kdt.pojavlaunch.Logger
import net.kdt.pojavlaunch.WaveBridge
import net.kdt.pojavlaunch.utils.JREUtils
import org.json.JSONObject
import org.lwjgl.glfw.CallbackBridge
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

private const val KEY_W = 87
private const val KEY_A = 65
private const val KEY_S = 83
private const val KEY_D = 68
private const val KEY_SPACE = 32
private const val KEY_SHIFT = 340
private const val KEY_CTRL = 341
private const val KEY_E = 69
private const val KEY_T = 84
private const val KEY_ESC = 256
private const val KEY_TAB = 258

@Composable
fun GameScreen(state: UiState, vm: WaveViewModel) {
    val context = LocalContext.current
    val plan = remember(state.launchPlan) {
        state.launchPlan?.let { runCatching { JSONObject(it) }.getOrNull() }
    }
    var menu by remember { mutableStateOf(false) }
    val launched = remember { AtomicBoolean(false) }
    val logPath = remember(plan) { plan?.optString("log").orEmpty() }
    var logText by remember { mutableStateOf("") }
    var gameReady by remember { mutableStateOf(false) }
    val uploadActive = remember { AtomicBoolean(true) }

    LaunchedEffect(logPath) {
        if (logPath.isBlank()) return@LaunchedEffect
        while (!gameReady) {
            val text = runCatching { File(logPath).readText() }.getOrDefault("")
            logText = text
            val reachedGame = text.contains("Sound engine started") ||
                text.contains("Backend library: LWJGL") ||
                text.contains("Setting user") ||
                text.contains("Created: 1024x1024x4") ||
                text.contains("Loaded 1 mods") ||
                text.contains("Narrator library")
            if (reachedGame || text.contains("Wave: JVM exited")) {
                gameReady = true
                uploadActive.set(false)
            }
            delay(300)
        }
    }

    BackHandler(enabled = true) { menu = !menu }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) {
                            if (plan == null) return
                            if (!launched.compareAndSet(false, true)) return
                            val w = width.coerceAtLeast(640)
                            val h = height.coerceAtLeast(480)
                            val log = plan.optString("log")
                            appendLog(log, "Wave: surface ${w}x$h, preparing runtime")
                            WaveCore.nativeUploadLog(log)
                            startLogcat(log)
                            appendLog(log, "Wave: load exithook")
                            WaveCore.nativeUploadLog(log)
                            runCatching { System.loadLibrary("exithook") }
                                .onFailure { appendLog(log, "Wave: exithook failed: $it") }
                            appendLog(log, "Wave: load pojavexec")
                            WaveCore.nativeUploadLog(log)
                            runCatching { System.loadLibrary("pojavexec") }
                                .onFailure { appendLog(log, "Wave: pojavexec failed: $it") }
                            appendLog(log, "Wave: natives loaded")
                            WaveCore.nativeUploadLog(log)
                            WaveBridge.context = ctx.applicationContext
                            CallbackBridge.windowWidth = w
                            CallbackBridge.windowHeight = h
                            CallbackBridge.physicalWidth = w
                            CallbackBridge.physicalHeight = h
                            CallbackBridge.mouseX = w / 2f
                            CallbackBridge.mouseY = h / 2f
                            runCatching { Logger.begin(log) }
                            Thread({
                                var ticks = 0
                                while (uploadActive.get()) {
                                    try {
                                        Thread.sleep(10000)
                                    } catch (_: InterruptedException) {
                                        break
                                    }
                                    ticks++
                                    if (ticks == 2 || ticks == 5) {
                                        appendLog(log, "Wave: threads " + threadSnapshot())
                                    }
                                    runCatching { WaveCore.nativeUploadLog(log) }
                                }
                            }, "WaveHeartbeat").start()
                            Thread({
                                try {
                                    appendLog(log, "Wave: JRE prepare")
                                    runCatching { Logger.appendToLog("Wave: JRE prepare") }
                                    JREUtils.prepare(
                                        ctx,
                                        plan.optString("jre"),
                                        plan.optString("game"),
                                        ctx.cacheDir.absolutePath,
                                        w,
                                        h,
                                        state.settings.renderer,
                                    )
                                    appendLog(log, "Wave: bridge window")
                                    WaveCore.nativeUploadLog(log)
                                    JREUtils.setupBridgeWindow(holder.surface)
                                    CallbackBridge.sendUpdateWindowSize(w, h)
                                    JREUtils.chdir(plan.optString("game"))
                                    appendLog(log, "Wave: starting JVM")
                                    val array = plan.getJSONArray("args")
                                    val args = Array(array.length()) { array.getString(it) }
                                    val nativeDir = ctx.applicationInfo.nativeLibraryDir
                                    for (i in args.indices) {
                                        if (args[i].startsWith("-Djava.library.path=")) {
                                            args[i] = args[i] + ":" + nativeDir
                                        }
                                    }
                                    appendLog(log, "Wave: JVM args " + args.size)
                                    WaveCore.nativeUploadLog(log)
                                    appendLog(log, "Wave: calling launchJVM")
                                    val withName = Array(args.size + 1) { if (it == 0) "java" else args[it - 1] }
                                    val code = try {
                                        VMLauncher.launchJVM(withName)
                                    } catch (t: Throwable) {
                                        appendLog(log, "Wave: JVM failed: ${t}")
                                        -1
                                    }
                                    appendLog(log, "Wave: JVM exited " + code)
                                    WaveCore.nativeGameExited(log, code)
                                    Handler(Looper.getMainLooper()).post { vm.gameExited(code) }
                                } catch (t: Throwable) {
                                    appendLog(log, "Wave: launch failed: ${t}")
                                    WaveCore.nativeGameExited(log, -1)
                                    Handler(Looper.getMainLooper()).post { vm.gameExited(-1) }
                                }
                            }, "WaveGame").start()
                        }

                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                            if (width <= 0 || height <= 0) return
                            CallbackBridge.windowWidth = width
                            CallbackBridge.windowHeight = height
                            CallbackBridge.sendUpdateWindowSize(width, height)
                        }

                        override fun surfaceDestroyed(holder: SurfaceHolder) {
                        }
                    })
                }
            },
        )

        if (!gameReady) {
            LoadingLogOverlay(
                version = state.selectedVersion,
                logText = logText,
            )
        } else if (!menu) {
            LookArea()
            ControlOverlay(onMenu = { menu = true })
        } else {
            GameMenu(
                onResume = { menu = false },
                onKey = { key ->
                    CallbackBridge.sendKeycode(key, '\u0000', 0, 0, true)
                    CallbackBridge.sendKeycode(key, '\u0000', 0, 0, false)
                },
                onQuit = {
                    Process.killProcess(Process.myPid())
                },
            )
        }
    }
}

@Composable
private fun LookArea() {
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                var x = CallbackBridge.mouseX
                var y = CallbackBridge.mouseY
                detectDragGestures(
                    onDragStart = { x = CallbackBridge.mouseX; y = CallbackBridge.mouseY },
                ) { change, drag ->
                    change.consume()
                    x = (x + drag.x * 2.2f).coerceIn(0f, CallbackBridge.windowWidth.toFloat())
                    y = (y + drag.y * 2.2f).coerceIn(0f, CallbackBridge.windowHeight.toFloat())
                    CallbackBridge.sendCursorPos(x, y)
                }
            },
    )
}

@Composable
private fun LoadingLogOverlay(version: String, logText: String) {
    val tail = remember(logText) { logText.lines().takeLast(120).joinToString("\n") }
    val scroll = rememberScrollState()
    LaunchedEffect(tail) { scroll.scrollTo(scroll.maxValue) }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.78f)
                .background(Color.Black.copy(alpha = 0.88f))
                .padding(12.dp),
        ) {
            Text(
                "Minecraft $version",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Логи запуска · live",
                color = Color(0xFF9BE89B),
                fontSize = 10.sp,
            )
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(scroll),
            ) {
                Text(
                    tail.ifBlank { "Ожидание запуска JVM…" },
                    color = Color(0xFFB8FFB8),
                    fontSize = 7.sp,
                    lineHeight = 9.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun ControlOverlay(onMenu: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        GameButton("МЕНЮ", Modifier.align(Alignment.TopStart).padding(12.dp), 64.dp, onMenu)
        Row(
            Modifier.align(Alignment.TopEnd).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GameButton("ЧАТ", Modifier.size(54.dp), 54.dp) { tapKey(KEY_T) }
            GameButton("ИНВ", Modifier.size(54.dp), 54.dp) { tapKey(KEY_E) }
        }

        Column(
            Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GameButton("W", Modifier.size(52.dp), 52.dp, holdKey(KEY_W))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GameButton("A", Modifier.size(52.dp), 52.dp, holdKey(KEY_A))
                GameButton("S", Modifier.size(52.dp), 52.dp, holdKey(KEY_S))
                GameButton("D", Modifier.size(52.dp), 52.dp, holdKey(KEY_D))
            }
        }

        Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameButton("ПРИС", Modifier.size(56.dp), 56.dp, holdKey(KEY_CTRL))
                GameButton("КРАСТЬ", Modifier.size(56.dp), 56.dp, holdKey(KEY_SHIFT))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameButton("УДАР", Modifier.size(68.dp), 68.dp, holdMouse(0))
                GameButton("ИСП", Modifier.size(68.dp), 68.dp, holdMouse(1))
            }
            GameButton("ПРЫЖОК", Modifier.size(86.dp), 86.dp, holdKey(KEY_SPACE))
        }

        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GameButton("1", Modifier.size(34.dp), 34.dp) { tapKey(49) }
            GameButton("2", Modifier.size(34.dp), 34.dp) { tapKey(50) }
            GameButton("3", Modifier.size(34.dp), 34.dp) { tapKey(51) }
            GameButton("4", Modifier.size(34.dp), 34.dp) { tapKey(52) }
            GameButton("5", Modifier.size(34.dp), 34.dp) { tapKey(53) }
        }
    }
}

@Composable
private fun GameButton(
    text: String,
    modifier: Modifier,
    size: androidx.compose.ui.unit.Dp,
    onHold: HoldHandler,
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .clip(CircleShape)
            .background(if (pressed) Color(0xCC5BBE4C) else Color(0x66000000))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onHold.press()
                        tryAwaitRelease()
                        onHold.release()
                        pressed = false
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = (size.value / 4.6f).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun GameButton(
    text: String,
    modifier: Modifier,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .clip(CircleShape)
            .background(if (pressed) Color(0xCC5BBE4C) else Color(0x66000000))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                        onClick()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = (size.value / 4.6f).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun GameMenu(onResume: () -> Unit, onKey: (Int) -> Unit, onQuit: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(280.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2B2B2B)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("ИГРА", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            McButton("Продолжить", primary = true) { onResume() }
            McButton("Пауза (ESC)") { onKey(KEY_ESC) }
            McButton("Инвентарь") { onKey(KEY_E) }
            McButton("Список игроков (TAB)") { onKey(KEY_TAB) }
            McButton("Выйти из игры") { onQuit() }
        }
    }
}

private fun tapKey(key: Int) {
    CallbackBridge.sendKeycode(key, '\u0000', 0, 0, true)
    CallbackBridge.sendKeycode(key, '\u0000', 0, 0, false)
}

private fun holdKey(key: Int) = HoldHandler(
    down = { CallbackBridge.sendKeycode(key, '\u0000', 0, 0, true) },
    up = { CallbackBridge.sendKeycode(key, '\u0000', 0, 0, false) },
)

private fun holdMouse(button: Int) = HoldHandler(
    down = { CallbackBridge.sendMouseKeycode(button, 0, true) },
    up = { CallbackBridge.sendMouseKeycode(button, 0, false) },
)

class HoldHandler(private val down: () -> Unit, private val up: () -> Unit) {
    constructor(block: (Boolean) -> Unit) : this({ block(true) }, { block(false) })
    fun press() = down()
    fun release() = up()
}

private fun threadSnapshot(): String = runCatching {
    File("/proc/self/task").listFiles()?.mapNotNull { task ->
        runCatching { File(task, "comm").readText().trim() }.getOrNull()
    }?.sorted()?.joinToString(",")
}.getOrNull() ?: "?"

private fun startLogcat(logPath: String) {
    if (logPath.isBlank()) return
    Thread({
        try {
            ProcessBuilder("logcat", "-c").start().waitFor()
            val process = ProcessBuilder(
                "logcat", "-v", "brief", "-s", "jrelog", "LIBGL", "NativeInput", "System.out", "System.err",
                "AndroidRuntime", "DEBUG", "libc",
            ).redirectErrorStream(true).start()
            process.inputStream.bufferedReader().forEachLine { line ->
                appendLog(logPath, line)
            }
        } catch (t: Throwable) {
            appendLog(logPath, "Wave: logcat failed: $t")
        }
    }, "WaveLogcat").start()
}

private fun appendLog(path: String, line: String) {
    if (path.isBlank()) return
    runCatching {
        synchronized(GameScreenLock) {
            File(path).appendText(line + "\n")
        }
    }
}

private val GameScreenLock = Any()
