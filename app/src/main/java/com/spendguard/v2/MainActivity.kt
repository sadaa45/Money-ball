package com.spendguard.v2

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

// ---------- Theme ----------
data class Palette(
    val bg: Color, val card: Color, val divider: Color,
    val text: Color, val sub: Color,
    val accent: Color, val gold: Color, val coral: Color, val onAccent: Color
)

val DarkPalette = Palette(
    bg = Color(0xFF1A1E21), card = Color(0xFF242A2D), divider = Color(0xFF2E353A),
    text = Color(0xFFF1F6F2), sub = Color(0xFF99A8C5),
    accent = Color(0xFF69AFDC), gold = Color(0xFFF2B84B), coral = Color(0xFFFF7B6B), onAccent = Color(0xFF1A1E21)
)
val LightPalette = Palette(
    bg = Color(0xFFF7F8FA), card = Color(0xFFFFFFFF), divider = Color(0xFFE3E7EC),
    text = Color(0xFF1A1E21), sub = Color(0xFF6B7684),
    accent = Color(0xFF3E8FC2), gold = Color(0xFFC98A1F), coral = Color(0xFFE05A4A), onAccent = Color(0xFFFFFFFF)
)

const val MONTHLY_BUDGET = 7000L
const val BOAT_LOOP_MS = 11500L

enum class CrewMood {
    NORMAL,
    THREAT,
    SAVINGS_FLEX_GUN,
    SAVINGS_THROW_GUN,
    SAVINGS_FINISH
}

enum class PendingReaction {
    NONE,
    THREAT,
    SAVINGS
}

data class Item(val id: Long, val name: String, val amount: Long, val bill: Boolean, val paid: Boolean = false)

fun rs(n: Long) = "Rs %,d".format(n)
fun now(pattern: String, time: Long = System.currentTimeMillis()): String =
    SimpleDateFormat(pattern, Locale.US).format(Date(time))

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContent { App() }
    }

    @Composable
    fun App() {
        val prefs = remember { getSharedPreferences("money", MODE_PRIVATE) }
        var dark by remember { mutableStateOf(prefs.getBoolean("dark", true)) }
        var peppaMode by remember { mutableStateOf(prefs.getBoolean("peppaMode", false)) }
        val c = if (dark) DarkPalette else LightPalette

        var month by remember { mutableStateOf(prefs.getString("month", null) ?: now("yyyy-MM")) }
        var savings by remember { mutableLongStateOf(prefs.getLong("savings", 0)) }
        var items by remember {
            val a = JSONArray(prefs.getString("items", "[]"))
            mutableStateOf(List(a.length()) { i ->
                val o = a.getJSONObject(i)
                Item(o.getLong("id"), o.getString("name"), o.getLong("amount"), o.getBoolean("bill"), o.getBoolean("paid"))
            })
        }
        fun save() {
            val a = JSONArray()
            items.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name)
                .put("amount", it.amount).put("bill", it.bill).put("paid", it.paid)) }
            prefs.edit().putString("month", month).putString("items", a.toString())
                .putLong("savings", savings).putBoolean("dark", dark).putBoolean("peppaMode", peppaMode).apply()
        }
        LaunchedEffect(Unit) {
            if (month != now("yyyy-MM")) {
                month = now("yyyy-MM")
                items = items.filter { it.bill }.map { it.copy(paid = false) }
            }
            save()
        }

        MaterialTheme(colorScheme = if (dark)
            darkColorScheme(primary = c.accent, onPrimary = c.onAccent, background = c.bg, surface = c.card, onSurface = c.text)
        else
            lightColorScheme(primary = c.accent, onPrimary = c.onAccent, background = c.bg, surface = c.card, onSurface = c.text)
        ) {
            Surface(Modifier.fillMaxSize(), color = c.bg) {
                Screen(
                    c = c,
                    items = items,
                    setItems = { items = it; save() },
                    savings = savings,
                    setSavings = { savings = it; save() },
                    dark = dark,
                    toggleDark = { dark = !dark; save() },
                    peppaMode = peppaMode,
                    togglePeppa = { peppaMode = !peppaMode; save() }
                )
            }
        }
    }

    @Composable
    fun Screen(
        c: Palette, items: List<Item>, setItems: (List<Item>) -> Unit,
        savings: Long, setSavings: (Long) -> Unit,
        dark: Boolean, toggleDark: () -> Unit,
        peppaMode: Boolean, togglePeppa: () -> Unit
    ) {
        var tab by remember { mutableIntStateOf(0) }
        var adding by remember { mutableStateOf(false) }
        var savingsOpen by remember { mutableStateOf(false) }
        var deleting by remember { mutableStateOf<Item?>(null) }
        var surgeSignal by remember { mutableIntStateOf(0) }

        var pendingReaction by remember { mutableStateOf(PendingReaction.NONE) }
        var activeReaction by remember { mutableStateOf(PendingReaction.NONE) }
        var reactionCycle by remember { mutableIntStateOf(0) }
        var crewMood by remember { mutableStateOf(CrewMood.NORMAL) }
        var boatCycleProgress by remember { mutableFloatStateOf(0f) }

        val gunThrowProgress = remember { Animatable(0f) }

        // If triggered near the end of the loop (> 0.85), wait until 0.15 of the next loop.
        LaunchedEffect(pendingReaction, boatCycleProgress) {
            if (pendingReaction == PendingReaction.NONE) return@LaunchedEffect
            val nearEnd = boatCycleProgress > 0.85f
            val canStartNow = !nearEnd && (boatCycleProgress >= 0.15f || activeReaction == PendingReaction.NONE)
            if (canStartNow) {
                activeReaction = pendingReaction
                pendingReaction = PendingReaction.NONE
                reactionCycle++
            }
        }

        LaunchedEffect(reactionCycle) {
            if (reactionCycle == 0 || activeReaction == PendingReaction.NONE) return@LaunchedEffect
            when (activeReaction) {
                PendingReaction.THREAT -> {
                    gunThrowProgress.snapTo(0f)
                    crewMood = CrewMood.THREAT
                    delay(BOAT_LOOP_MS)
                    crewMood = CrewMood.NORMAL
                    activeReaction = PendingReaction.NONE
                }
                PendingReaction.SAVINGS -> {
                    gunThrowProgress.snapTo(0f)
                    crewMood = CrewMood.SAVINGS_FLEX_GUN
                    delay((BOAT_LOOP_MS * 0.22f).toLong())

                    crewMood = CrewMood.SAVINGS_THROW_GUN
                    gunThrowProgress.animateTo(1f, tween((BOAT_LOOP_MS * 0.43f).toInt(), easing = LinearEasing))

                    crewMood = CrewMood.SAVINGS_FINISH
                    delay((BOAT_LOOP_MS * 0.35f).toLong())

                    crewMood = CrewMood.NORMAL
                    gunThrowProgress.snapTo(0f)
                    activeReaction = PendingReaction.NONE
                }
                PendingReaction.NONE -> Unit
            }
        }

        val bills = tab == 1
        val spent = items.filter { !it.bill }.sumOf { it.amount }
        val reserved = items.filter { it.bill }.sumOf { it.amount }
        val budget = MONTHLY_BUDGET
        val free = budget - spent - reserved
        val cal = Calendar.getInstance()
        val totalDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val daysLeft = totalDays - cal.get(Calendar.DAY_OF_MONTH) + 1
        val fraction = (free.toFloat() / budget.toFloat()).coerceIn(0f, 1f)

        Box(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(Modifier.fillMaxSize()) {

                // ---- Fixed header: title, savings/theme/peppa buttons, add-expense button ----
                Column(Modifier.padding(24.dp, 20.dp, 24.dp, 0.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(now("MMMM yyyy"), fontSize = 13.sp, color = c.sub)
                            Text("First Mate", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.text)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(onClick = { savingsOpen = true }, modifier = Modifier.size(40.dp),
                                shape = CircleShape, color = c.gold) {
                                Box(contentAlignment = Alignment.Center) { Text("🪙", fontSize = 18.sp) }
                            }
                            Surface(onClick = toggleDark, modifier = Modifier.size(40.dp),
                                shape = CircleShape, color = c.card) {
                                Box(contentAlignment = Alignment.Center) { Text(if (dark) "☀" else "🌙", fontSize = 18.sp) }
                            }
                            Surface(onClick = togglePeppa, modifier = Modifier.size(40.dp),
                                shape = CircleShape, color = if (peppaMode) c.coral else c.card) {
                                Box(contentAlignment = Alignment.Center) { Text(if (peppaMode) "🐱" else "🐷", fontSize = 18.sp) }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        onClick = { adding = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = if (bills) c.gold else c.accent
                    ) {
                        Box(Modifier.padding(0.dp, 14.dp), contentAlignment = Alignment.Center) {
                            Text(if (bills) "+ Reserve money" else "+ Add expense",
                                fontWeight = FontWeight.Bold, fontSize = 14.sp, color = c.onAccent)
                        }
                    }
                }

                // ---- Scrollable middle: gauges, stats, tabs, list ----
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(24.dp, 18.dp, 24.dp, 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Thermometer(fraction, c, Modifier.width(64.dp))
                            Column(Modifier.weight(1f).height(200.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("Free to spend", fontSize = 13.sp, color = c.sub)
                                    val animatedFree by animateIntAsState(free.toInt(), tween(600), label = "free")
                                    Text(rs(animatedFree.toLong()), fontSize = 38.sp, fontWeight = FontWeight.ExtraBold,
                                        color = if (free < 0) c.coral else c.text)
                                    Text(if (free < 0) "You are over budget"
                                        else "${rs(if (daysLeft > 0) free / daysLeft else free)} a day · $daysLeft days left",
                                        fontSize = 13.sp, color = c.accent)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    DayDial(daysLeft, totalDays, c)
                                    Text("Days remaining this month, at your current pace.",
                                        fontSize = 12.sp, color = c.sub, modifier = Modifier.width(140.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(24.dp))
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.card).padding(14.dp, 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            Stat("Spent", rs(spent), c.coral, c)
                            Box(Modifier.width(1.dp).fillMaxHeight().background(c.divider))
                            Stat("Reserved bills", rs(reserved), c.gold, c)
                            Box(Modifier.width(1.dp).fillMaxHeight().background(c.divider))
                            Stat("Savings", rs(savings), c.gold, c, onClick = { savingsOpen = true })
                        }
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillTab("Spending", tab == 0, c) { tab = 0 }
                            PillTab("Reserved bills", tab == 1, c) { tab = 1 }
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                    val shown = items.filter { it.bill == bills }.reversed()
                    if (shown.isEmpty()) item {
                        Text(if (bills) "Add your gym fee, extras or savings to set that money aside."
                            else "Nothing spent yet. Add your first expense.",
                            Modifier.padding(4.dp, 12.dp), color = c.sub, fontSize = 13.sp)
                    }
                    items(shown, key = { it.id }) { x ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card)
                            .clickable { deleting = x }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(x.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = c.text)
                                Text(if (!x.bill) now("d MMM, h:mm a", x.id) else if (x.paid) "Paid" else "Set aside",
                                    fontSize = 11.sp, color = c.sub)
                            }
                            Text(rs(x.amount), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = c.text)
                            if (x.bill) Checkbox(x.paid, { p ->
                                setItems(items.map { if (it.id == x.id) it.copy(paid = p) else it })
                            })
                        }
                    }
                }

                // ---- Fixed footer: ocean + detailed cartoon boat ----
                OceanScene(
                    c = c,
                    peppaMode = peppaMode,
                    surgeSignal = surgeSignal,
                    crewMood = crewMood,
                    gunThrowProgress = gunThrowProgress.value,
                    reactionCycle = reactionCycle,
                    onCycleProgress = { boatCycleProgress = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (adding) Entry(c, if (bills) "Reserve money" else "Add expense", true,
            if (bills) listOf("Gym fee", "Extras", "Savings") else listOf("Food", "Transport", "Internet"),
            { adding = false }) { name, amount ->
            setItems(items + Item(System.currentTimeMillis(), name, amount, bills))
            if (!bills) {
                pendingReaction = PendingReaction.THREAT
            }
            adding = false
        }
        if (savingsOpen) SavingsEntry(c, savings, { savingsOpen = false },
            onAdd = { newValue ->
                setSavings(newValue)
                surgeSignal++
                pendingReaction = PendingReaction.SAVINGS
                savingsOpen = false
            },
            onSubtract = { newValue -> setSavings(newValue); savingsOpen = false }
        )
        deleting?.let { x ->
            AlertDialog({ deleting = null },
                title = { Text("Delete ${x.name}?") },
                text = { Text("${rs(x.amount)} will go back to free money.") },
                confirmButton = { TextButton({ setItems(items - x); deleting = null }) { Text("Delete", color = c.coral) } },
                dismissButton = { TextButton({ deleting = null }) { Text("Keep") } })
        }
    }

    @Composable
    fun Stat(label: String, value: String, color: Color, c: Palette, onClick: (() -> Unit)? = null) {
        Column(Modifier.let { if (onClick != null) it.clickable(onClick = onClick) else it }) {
            Text(label, fontSize = 11.sp, color = c.sub)
            Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }

    @Composable
    fun PillTab(label: String, selected: Boolean, c: Palette, onClick: () -> Unit) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(10.dp),
            color = if (selected) c.accent else Color.Transparent
        ) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = if (selected) c.onAccent else c.sub,
                modifier = Modifier.padding(16.dp, 8.dp))
        }
    }

    // ---------- Ocean + cartoon boat animation ----------
    @Composable
    fun OceanScene(
        c: Palette,
        peppaMode: Boolean,
        surgeSignal: Int,
        crewMood: CrewMood,
        gunThrowProgress: Float,
        reactionCycle: Int,
        onCycleProgress: (Float) -> Unit,
        modifier: Modifier = Modifier
    ) {
        val infinite = rememberInfiniteTransition(label = "ocean")

        val cycleProgress by infinite.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(BOAT_LOOP_MS.toInt(), easing = LinearEasing), RepeatMode.Restart),
            label = "cycleProgress"
        )
        LaunchedEffect(cycleProgress) {
            onCycleProgress(cycleProgress)
        }

        val boatProgress = -0.22f + cycleProgress * 1.44f
        val bobPhase by infinite.animateFloat(
            initialValue = 0f, targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
            label = "bob"
        )
        val wavePhase by infinite.animateFloat(
            initialValue = 0f, targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart),
            label = "wave"
        )

        val recoil = remember { Animatable(0f) }
        LaunchedEffect(reactionCycle) {
            if (reactionCycle == 0) return@LaunchedEffect
            if (crewMood == CrewMood.THREAT || crewMood == CrewMood.SAVINGS_FLEX_GUN) {
                recoil.snapTo(1f)
                recoil.animateTo(0f, tween(380, easing = FastOutSlowInEasing))
            }
        }

        val bigWave = remember { Animatable(0f) }

        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(6000, 10000))
                bigWave.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
                bigWave.animateTo(0f, tween(1500, easing = FastOutSlowInEasing))
            }
        }
        LaunchedEffect(surgeSignal) {
            if (surgeSignal > 0) {
                bigWave.animateTo(1f, tween(500, easing = FastOutSlowInEasing))
                bigWave.animateTo(0f, tween(1300, easing = FastOutSlowInEasing))
            }
        }

        Box(modifier.height(178.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val waterLine = h * 0.56f

                drawRect(c.bg, size = Size(w, waterLine))
                drawRect(
                    Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.55f), c.accent.copy(alpha = 0.95f))),
                    topLeft = Offset(0f, waterLine), size = Size(w, h - waterLine)
                )

                val baseAmp = 4.dp.toPx() + bigWave.value * 14.dp.toPx()

                fun wave(amp: Float, phase: Float, yOffset: Float, alpha: Float) {
                    val path = Path()
                    path.moveTo(0f, h)
                    path.lineTo(0f, waterLine + yOffset)
                    var x = 0f
                    while (x <= w) {
                        val y = waterLine + yOffset + sin((x / w) * 4 * Math.PI + phase).toFloat() * amp
                        path.lineTo(x, y)
                        x += 6f
                    }
                    path.lineTo(w, h)
                    path.close()
                    drawPath(path, c.accent.copy(alpha = alpha))
                }
                wave(baseAmp * 0.6f, wavePhase + 1.5f, 14.dp.toPx(), 0.45f)
                wave(baseAmp, wavePhase, 0f, 0.92f)

                val boatX = boatProgress * w
                val bob = sin(bobPhase) * 4.dp.toPx()
                val lift = bigWave.value * 12.dp.toPx()
                val boatY = waterLine + 4.dp.toPx() + bob - lift
                val tilt = sin(bobPhase * 0.7f) * 3.5f + bigWave.value * 8f

                // Detailed cartoon boat + bucket behind crew + Cat or Peppa
                rotate(degrees = tilt, pivot = Offset(boatX, boatY)) {
                    val boatW = 132.dp.toPx()
                    val boatH = 112.dp.toPx()
                    translate(left = boatX - boatW * 0.52f, top = boatY - boatH * 0.76f) {
                        drawCartoonBoatScene(boatW, boatH, bobPhase, wavePhase, peppaMode, crewMood, recoil.value, c)
                    }
                }

                // Thrown gun arc & underwater to-and-fro sinking motion
                if (crewMood == CrewMood.SAVINGS_THROW_GUN) {
                    val startX = boatX + 22.dp.toPx()
                    val startY = boatY - 24.dp.toPx()
                    val splashX = boatX + 74.dp.toPx()
                    val splashY = waterLine + 10.dp.toPx()

                    if (gunThrowProgress < 0.36f) {
                        val t = gunThrowProgress / 0.36f
                        val gx = startX + (splashX - startX) * t
                        val arcLift = sin(t * Math.PI).toFloat() * 34.dp.toPx()
                        val gy = startY + (splashY - startY) * t - arcLift
                        drawCartoonPistol(
                            origin = Offset(gx, gy),
                            angleDeg = -45f + t * 140f,
                            ink = Color(0xFF1A2228)
                        )
                    } else {
                        val sinkT = ((gunThrowProgress - 0.36f) / 0.64f).coerceIn(0f, 1f)
                        val sway = sin(sinkT * Math.PI * 5.0).toFloat() * 14.dp.toPx() * (1f - sinkT * 0.35f)
                        val gy = splashY + sinkT * (h - splashY - 14.dp.toPx())
                        val gx = splashX + sway
                        val tiltAngle = sin(sinkT * Math.PI * 5.0).toFloat() * 28f

                        if (sinkT < 0.25f) {
                            val ringAlpha = (1f - sinkT / 0.25f) * 0.65f
                            drawOval(
                                color = Color.White.copy(alpha = ringAlpha),
                                topLeft = Offset(splashX - 18.dp.toPx(), splashY - 4.dp.toPx()),
                                size = Size(36.dp.toPx(), 10.dp.toPx()),
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }

                        drawCartoonPistol(
                            origin = Offset(gx, gy),
                            angleDeg = tiltAngle,
                            ink = Color(0xFF1A2228).copy(alpha = 0.85f)
                        )
                    }
                }

                // Subtle foam crest around the waterline
                drawLine(
                    color = Color.White.copy(alpha = 0.28f),
                    start = Offset((boatX - 68.dp.toPx()).coerceAtLeast(0f), waterLine + 3.dp.toPx() + bob * 0.5f),
                    end = Offset((boatX + 68.dp.toPx()).coerceAtMost(w), waterLine + 3.dp.toPx() + bob * 0.5f),
                    strokeWidth = 2.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }

    private fun DrawScope.drawCartoonBoatScene(
        w: Float,
        h: Float,
        bobPhase: Float,
        wavePhase: Float,
        peppaMode: Boolean,
        crewMood: CrewMood,
        recoil: Float,
        c: Palette
    ) {
        val ink = Color(0xFF1A2228)
        val woodLight = Color(0xFFC68B59)
        val woodMid = Color(0xFF966136)
        val woodDark = Color(0xFF6A4121)

        val mastX = w * 0.56f
        val deckY = h * 0.70f

        // Fluttering pennant flag
        val flagWave = sin(wavePhase * 2f) * 3.dp.toPx()
        val flag = Path().apply {
            moveTo(mastX, h * 0.06f)
            quadraticBezierTo(mastX + w * 0.11f, h * 0.05f + flagWave, mastX + w * 0.20f, h * 0.11f + flagWave)
            lineTo(mastX, h * 0.16f)
            close()
        }
        drawPath(flag, c.coral)
        drawPath(flag, ink, style = Stroke(width = 1.6.dp.toPx(), join = StrokeJoin.Round))

        // Mast & yardarm
        drawLine(woodDark, Offset(mastX, h * 0.06f), Offset(mastX, deckY), strokeWidth = 4.5.dp.toPx(), cap = StrokeCap.Round)
        drawLine(woodDark, Offset(mastX - w * 0.22f, h * 0.22f), Offset(mastX + w * 0.22f, h * 0.22f), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)

        // Sails
        val sail = Path().apply {
            moveTo(mastX + 2f, h * 0.23f)
            quadraticBezierTo(mastX + w * 0.34f, h * 0.42f, mastX + w * 0.26f, deckY - 6f)
            lineTo(mastX + 2f, deckY - 4f)
            close()
        }
        drawPath(sail, Color(0xFFF9F6EE))
        val sailStripe = Path().apply {
            moveTo(mastX + 2f, h * 0.46f)
            quadraticBezierTo(mastX + w * 0.28f, h * 0.52f, mastX + w * 0.26f, deckY - 6f)
            lineTo(mastX + 2f, deckY - 4f)
            close()
        }
        drawPath(sailStripe, c.accent.copy(alpha = 0.28f))
        drawPath(sail, ink, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))

        val jib = Path().apply {
            moveTo(mastX - 2f, h * 0.24f)
            quadraticBezierTo(mastX - w * 0.22f, h * 0.46f, w * 0.14f, deckY - 4f)
            lineTo(mastX - 2f, deckY - 4f)
            close()
        }
        drawPath(jib, Color(0xFFEDE8DC))
        drawPath(jib, ink, style = Stroke(width = 1.8.dp.toPx(), join = StrokeJoin.Round))

        // ---- Bucket behind crew ----
        val bx = w * 0.72f
        val by = deckY - 16.dp.toPx()
        val bw = 20.dp.toPx()
        val bh = 18.dp.toPx()
        drawArc(
            color = Color(0xFFD5DCE2),
            startAngle = 180f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(bx, by - 7.dp.toPx()), size = Size(bw, 14.dp.toPx()),
            style = Stroke(width = 1.8.dp.toPx())
        )
        val bucket = Path().apply {
            moveTo(bx, by); lineTo(bx + bw, by); lineTo(bx + bw * 0.84f, by + bh); lineTo(bx + bw * 0.16f, by + bh); close()
        }
        drawPath(bucket, Color(0xFF9EB0BE))
        drawRect(Color(0xFFBDCAD4), topLeft = Offset(bx - 1.dp.toPx(), by - 1.dp.toPx()), size = Size(bw + 2.dp.toPx(), 4.dp.toPx()))
        drawCircle(c.gold, radius = 3.dp.toPx(), center = Offset(bx + bw * 0.55f, by - 1.dp.toPx()))
        drawPath(bucket, ink, style = Stroke(width = 1.8.dp.toPx(), join = StrokeJoin.Round))

        // ---- Crew character: Cat (default) or Peppa Pig Mogger ----
        val crewX = w * 0.42f - recoil * 3.dp.toPx()
        val crewY = deckY - 18.dp.toPx() + sin(bobPhase * 1.2f) * 1.2.dp.toPx()

        if (peppaMode) {
            drawPeppaCrew(crewX, crewY, deckY, wavePhase, crewMood, recoil, ink, c)
        } else {
            drawCatCrew(crewX, crewY, deckY, wavePhase, crewMood, recoil, ink, c)
        }

        // ---- Detailed boat hull ----
        val hull = Path().apply {
            moveTo(w * 0.08f, deckY); lineTo(w * 0.94f, deckY)
            quadraticBezierTo(w * 0.88f, h * 0.94f, w * 0.72f, h * 0.96f)
            lineTo(w * 0.28f, h * 0.96f)
            quadraticBezierTo(w * 0.14f, h * 0.92f, w * 0.08f, deckY); close()
        }
        drawPath(hull, woodMid)

        val hullShade = Path().apply {
            moveTo(w * 0.14f, deckY + 13.dp.toPx()); lineTo(w * 0.89f, deckY + 13.dp.toPx())
            quadraticBezierTo(w * 0.85f, h * 0.94f, w * 0.72f, h * 0.96f)
            lineTo(w * 0.28f, h * 0.96f)
            quadraticBezierTo(w * 0.18f, h * 0.92f, w * 0.14f, deckY + 13.dp.toPx()); close()
        }
        drawPath(hullShade, woodDark.copy(alpha = 0.65f))

        drawLine(woodDark, Offset(w * 0.12f, deckY + 7.dp.toPx()), Offset(w * 0.91f, deckY + 7.dp.toPx()), strokeWidth = 1.6.dp.toPx())
        drawLine(woodDark, Offset(w * 0.17f, deckY + 16.dp.toPx()), Offset(w * 0.87f, deckY + 16.dp.toPx()), strokeWidth = 1.6.dp.toPx())

        drawRoundRect(woodLight, Offset(w * 0.06f, deckY - 3.dp.toPx()), Size(w * 0.90f, 6.dp.toPx()), CornerRadius(4.dp.toPx(), 4.dp.toPx()))
        drawPath(hull, ink, style = Stroke(2.2.dp.toPx(), join = StrokeJoin.Round))
    }

    private fun DrawScope.drawCatCrew(
        catX: Float,
        catY: Float,
        deckY: Float,
        wavePhase: Float,
        crewMood: CrewMood,
        recoil: Float,
        ink: Color,
        c: Palette
    ) {
        val catOrange = Color(0xFFF39C4A)
        val catCream = Color(0xFFFFEED9)
        val catStripe = Color(0xFFD2762B)
        val innerEar = Color(0xFFFFB5B8)

        // Tail wagging
        val tailWag = sin(wavePhase * 2.2f) * 5.dp.toPx()
        val tail = Path().apply {
            moveTo(catX - 13.dp.toPx(), catY + 18.dp.toPx())
            quadraticBezierTo(catX - 28.dp.toPx(), catY + 16.dp.toPx() + tailWag, catX - 24.dp.toPx(), catY + 2.dp.toPx() + tailWag)
        }
        drawPath(tail, ink, style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round))
        drawPath(tail, catOrange, style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round))

        // Torso + sailor scarf + gold badge
        drawRoundRect(catOrange, Offset(catX - 15.dp.toPx(), catY + 2.dp.toPx()), Size(30.dp.toPx(), 22.dp.toPx()), CornerRadius(11.dp.toPx(), 11.dp.toPx()))
        drawRoundRect(catCream, Offset(catX - 7.dp.toPx(), catY + 7.dp.toPx()), Size(14.dp.toPx(), 15.dp.toPx()), CornerRadius(7.dp.toPx(), 7.dp.toPx()))
        drawRoundRect(c.accent, Offset(catX - 13.dp.toPx(), catY + 3.dp.toPx()), Size(26.dp.toPx(), 6.dp.toPx()), CornerRadius(3.dp.toPx(), 3.dp.toPx()))
        drawCircle(c.gold, radius = 2.6.dp.toPx(), center = Offset(catX, catY + 6.dp.toPx()))
        drawRoundRect(ink, Offset(catX - 15.dp.toPx(), catY + 2.dp.toPx()), Size(30.dp.toPx(), 22.dp.toPx()), CornerRadius(11.dp.toPx(), 11.dp.toPx()), style = Stroke(1.6.dp.toPx()))

        // Ears + inner shading
        val leftEar = Path().apply {
            moveTo(catX - 14.dp.toPx(), catY - 4.dp.toPx()); lineTo(catX - 17.dp.toPx(), catY - 20.dp.toPx()); lineTo(catX - 3.dp.toPx(), catY - 12.dp.toPx()); close()
        }
        val rightEar = Path().apply {
            moveTo(catX + 14.dp.toPx(), catY - 4.dp.toPx()); lineTo(catX + 17.dp.toPx(), catY - 20.dp.toPx()); lineTo(catX + 3.dp.toPx(), catY - 12.dp.toPx()); close()
        }
        val leftInner = Path().apply {
            moveTo(catX - 12.dp.toPx(), catY - 6.dp.toPx()); lineTo(catX - 14.dp.toPx(), catY - 16.dp.toPx()); lineTo(catX - 6.dp.toPx(), catY - 11.dp.toPx()); close()
        }
        val rightInner = Path().apply {
            moveTo(catX + 12.dp.toPx(), catY - 6.dp.toPx()); lineTo(catX + 14.dp.toPx(), catY - 16.dp.toPx()); lineTo(catX + 6.dp.toPx(), catY - 11.dp.toPx()); close()
        }
        drawPath(leftEar, catOrange); drawPath(rightEar, catOrange)
        drawPath(leftInner, innerEar); drawPath(rightInner, innerEar)
        drawPath(leftEar, ink, style = Stroke(1.8.dp.toPx(), join = StrokeJoin.Round))
        drawPath(rightEar, ink, style = Stroke(1.8.dp.toPx(), join = StrokeJoin.Round))

        // Head & stripes
        drawOval(catOrange, Offset(catX - 18.dp.toPx(), catY - 15.dp.toPx()), Size(36.dp.toPx(), 27.dp.toPx()))
        drawOval(catCream, Offset(catX - 10.dp.toPx(), catY - 1.dp.toPx()), Size(20.dp.toPx(), 12.dp.toPx()))
        for (dx in listOf(-5.dp.toPx(), 0f, 5.dp.toPx())) {
            drawLine(catStripe, Offset(catX + dx, catY - 14.dp.toPx()), Offset(catX + dx, catY - 8.dp.toPx()), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
        drawOval(ink, Offset(catX - 18.dp.toPx(), catY - 15.dp.toPx()), Size(36.dp.toPx(), 27.dp.toPx()), style = Stroke(1.8.dp.toPx()))

        // Rosy cheeks & whiskers
        drawCircle(Color(0xFFFF8E9E).copy(alpha = 0.45f), radius = 3.2.dp.toPx(), center = Offset(catX - 12.dp.toPx(), catY + 3.dp.toPx()))
        drawCircle(Color(0xFFFF8E9E).copy(alpha = 0.45f), radius = 3.2.dp.toPx(), center = Offset(catX + 12.dp.toPx(), catY + 3.dp.toPx()))
        for (dir in listOf(-1f, 1f)) {
            drawLine(ink, Offset(catX + dir * 13.dp.toPx(), catY + 1.dp.toPx()), Offset(catX + dir * 23.dp.toPx(), catY - 1.dp.toPx()), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
            drawLine(ink, Offset(catX + dir * 13.dp.toPx(), catY + 4.dp.toPx()), Offset(catX + dir * 22.dp.toPx(), catY + 5.dp.toPx()), strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round)
        }

        // Eyes
        if (crewMood == CrewMood.SAVINGS_FINISH) {
            drawArc(ink, 180f, 180f, false, Offset(catX - 10.dp.toPx(), catY - 4.dp.toPx()), Size(7.dp.toPx(), 6.dp.toPx()), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            drawArc(ink, 180f, 180f, false, Offset(catX + 3.dp.toPx(), catY - 4.dp.toPx()), Size(7.dp.toPx(), 6.dp.toPx()), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        } else {
            drawCircle(Color.White, radius = 4.2.dp.toPx(), center = Offset(catX - 6.5.dp.toPx(), catY - 2.dp.toPx()))
            drawCircle(Color.White, radius = 4.2.dp.toPx(), center = Offset(catX + 6.5.dp.toPx(), catY - 2.dp.toPx()))
            drawCircle(ink, radius = 2.5.dp.toPx(), center = Offset(catX - 6.dp.toPx(), catY - 2.dp.toPx()))
            drawCircle(ink, radius = 2.5.dp.toPx(), center = Offset(catX + 6.dp.toPx(), catY - 2.dp.toPx()))
            drawCircle(Color.White, radius = 1.1.dp.toPx(), center = Offset(catX - 5.2.dp.toPx(), catY - 3.dp.toPx()))
            drawCircle(Color.White, radius = 1.1.dp.toPx(), center = Offset(catX + 6.8.dp.toPx(), catY - 3.dp.toPx()))
            if (crewMood == CrewMood.THREAT || crewMood == CrewMood.SAVINGS_FLEX_GUN) {
                drawLine(ink, Offset(catX - 11.dp.toPx(), catY - 7.dp.toPx()), Offset(catX - 2.dp.toPx(), catY - 4.dp.toPx()), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(ink, Offset(catX + 11.dp.toPx(), catY - 7.dp.toPx()), Offset(catX + 2.dp.toPx(), catY - 4.dp.toPx()), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
            }
        }

        // Nose & mouth
        drawCircle(Color(0xFFFF9AA2), radius = 2.2.dp.toPx(), center = Offset(catX, catY + 2.5.dp.toPx()))
        if (crewMood == CrewMood.THREAT) {
            drawLine(ink, Offset(catX - 4.dp.toPx(), catY + 6.5.dp.toPx()), Offset(catX + 4.dp.toPx(), catY + 6.5.dp.toPx()), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
        } else {
            drawArc(ink, 0f, 180f, false, Offset(catX - 5.dp.toPx(), catY + 2.5.dp.toPx()), Size(5.dp.toPx(), 4.dp.toPx()), style = Stroke(1.4.dp.toPx()))
            drawArc(ink, 0f, 180f, false, Offset(catX, catY + 2.5.dp.toPx()), Size(5.dp.toPx(), 4.dp.toPx()), style = Stroke(1.4.dp.toPx()))
        }

        // Paws / Reaction props
        when (crewMood) {
            CrewMood.NORMAL -> {
                drawCircle(catCream, radius = 4.5.dp.toPx(), center = Offset(catX - 10.dp.toPx(), deckY - 1.dp.toPx()))
                drawCircle(catCream, radius = 4.5.dp.toPx(), center = Offset(catX + 10.dp.toPx(), deckY - 1.dp.toPx()))
                drawCircle(ink, radius = 4.5.dp.toPx(), center = Offset(catX - 10.dp.toPx(), deckY - 1.dp.toPx()), style = Stroke(1.4.dp.toPx()))
                drawCircle(ink, radius = 4.5.dp.toPx(), center = Offset(catX + 10.dp.toPx(), deckY - 1.dp.toPx()), style = Stroke(1.4.dp.toPx()))
            }
            CrewMood.THREAT -> {
                drawCircle(catCream, radius = 4.5.dp.toPx(), center = Offset(catX - 10.dp.toPx(), deckY - 1.dp.toPx()))
                drawCartoonPistol(origin = Offset(catX + 12.dp.toPx(), catY + 8.dp.toPx()), angleDeg = -8f - recoil * 12f, ink = ink)
                drawCircle(catCream, radius = 4.5.dp.toPx(), center = Offset(catX + 13.dp.toPx(), catY + 9.dp.toPx()))
            }
            CrewMood.SAVINGS_FLEX_GUN -> {
                drawCartoonPistol(origin = Offset(catX + 13.dp.toPx(), catY + 2.dp.toPx()), angleDeg = -58f - recoil * 14f, ink = ink)
                drawCircle(catCream, radius = 4.5.dp.toPx(), center = Offset(catX + 13.dp.toPx(), catY + 5.dp.toPx()))
                drawCircle(catCream, radius = 4.5.dp.toPx(), center = Offset(catX - 11.dp.toPx(), catY + 4.dp.toPx()))
            }
            CrewMood.SAVINGS_THROW_GUN -> {
                drawCircle(catCream, radius = 4.5.dp.toPx(), center = Offset(catX - 10.dp.toPx(), deckY - 1.dp.toPx()))
                drawCircle(catCream, radius = 4.5.dp.toPx(), center = Offset(catX + 14.dp.toPx(), catY + 2.dp.toPx()))
            }
            CrewMood.SAVINGS_FINISH -> {
                drawCircle(catCream, radius = 4.5.dp.toPx(), center = Offset(catX - 10.dp.toPx(), deckY - 1.dp.toPx()))
                val px = catX + 14.dp.toPx()
                val py = catY + 4.dp.toPx()
                drawRoundRect(catCream, Offset(px - 4.dp.toPx(), py - 4.dp.toPx()), Size(10.dp.toPx(), 9.dp.toPx()), CornerRadius(3.dp.toPx(), 3.dp.toPx()))
                drawRoundRect(catCream, Offset(px - 1.dp.toPx(), py - 12.dp.toPx()), Size(5.dp.toPx(), 9.dp.toPx()), CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()))
                drawRoundRect(ink, Offset(px - 4.dp.toPx(), py - 4.dp.toPx()), Size(10.dp.toPx(), 9.dp.toPx()), CornerRadius(3.dp.toPx(), 3.dp.toPx()), style = Stroke(1.6.dp.toPx()))
            }
        }
    }

    private fun DrawScope.drawPeppaCrew(
        pigX: Float,
        pigY: Float,
        deckY: Float,
        wavePhase: Float,
        crewMood: CrewMood,
        recoil: Float,
        ink: Color,
        c: Palette
    ) {
        val isChad = crewMood == CrewMood.SAVINGS_FINISH
        val pigPink = if (isChad) Color(0xFFF29BB2) else Color(0xFFFFB5C5)
        val pigShade = if (isChad) Color(0xFFD9728F) else Color(0xFFE58CA3)
        val cheekRose = Color(0xFFFF7A9A)

        // Curly tail
        val tailCurl = Path().apply {
            moveTo(pigX - 14.dp.toPx(), pigY + 17.dp.toPx())
            quadraticBezierTo(pigX - 25.dp.toPx(), pigY + 12.dp.toPx() + sin(wavePhase * 2f) * 3.dp.toPx(),
                pigX - 21.dp.toPx(), pigY + 6.dp.toPx())
        }
        drawPath(tailCurl, ink, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))

        // Torso + sailor collar
        val torsoW = if (isChad) 34.dp.toPx() else 28.dp.toPx()
        drawRoundRect(pigPink, Offset(pigX - torsoW * 0.5f, pigY + 2.dp.toPx()), Size(torsoW, 22.dp.toPx()), CornerRadius(11.dp.toPx(), 11.dp.toPx()))
        drawRoundRect(c.coral, Offset(pigX - torsoW * 0.44f, pigY + 3.dp.toPx()), Size(torsoW * 0.88f, 6.dp.toPx()), CornerRadius(3.dp.toPx(), 3.dp.toPx()))
        drawRoundRect(ink, Offset(pigX - torsoW * 0.5f, pigY + 2.dp.toPx()), Size(torsoW, 22.dp.toPx()), CornerRadius(11.dp.toPx(), 11.dp.toPx()), style = Stroke(1.6.dp.toPx()))

        // Ears
        drawOval(pigPink, Offset(pigX - 15.dp.toPx(), pigY - 22.dp.toPx()), Size(8.dp.toPx(), 13.dp.toPx()))
        drawOval(pigPink, Offset(pigX - 2.dp.toPx(), pigY - 23.dp.toPx()), Size(8.dp.toPx(), 13.dp.toPx()))
        drawOval(ink, Offset(pigX - 15.dp.toPx(), pigY - 22.dp.toPx()), Size(8.dp.toPx(), 13.dp.toPx()), style = Stroke(1.6.dp.toPx()))
        drawOval(ink, Offset(pigX - 2.dp.toPx(), pigY - 23.dp.toPx()), Size(8.dp.toPx(), 13.dp.toPx()), style = Stroke(1.6.dp.toPx()))

        if (isChad) {
            // Chiseled Chad Peppa head + sharp jawline mog
            val chadHead = Path().apply {
                moveTo(pigX - 17.dp.toPx(), pigY - 12.dp.toPx())
                lineTo(pigX + 13.dp.toPx(), pigY - 13.dp.toPx())
                lineTo(pigX + 27.dp.toPx(), pigY - 4.dp.toPx())
                lineTo(pigX + 21.dp.toPx(), pigY + 4.dp.toPx())
                lineTo(pigX + 14.dp.toPx(), pigY + 15.dp.toPx())
                lineTo(pigX - 4.dp.toPx(), pigY + 14.dp.toPx())
                lineTo(pigX - 18.dp.toPx(), pigY + 4.dp.toPx())
                close()
            }
            drawPath(chadHead, pigPink)
            drawLine(pigShade, Offset(pigX + 20.dp.toPx(), pigY + 3.dp.toPx()), Offset(pigX + 14.dp.toPx(), pigY + 14.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            drawPath(chadHead, ink, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))

            drawLine(ink, Offset(pigX - 11.dp.toPx(), pigY - 6.dp.toPx()), Offset(pigX - 1.dp.toPx(), pigY - 3.dp.toPx()), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(ink, Offset(pigX + 2.dp.toPx(), pigY - 3.dp.toPx()), Offset(pigX + 12.dp.toPx(), pigY - 6.dp.toPx()), strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
            drawOval(ink, Offset(pigX - 10.dp.toPx(), pigY - 3.dp.toPx()), Size(7.dp.toPx(), 3.2.dp.toPx()))
            drawOval(ink, Offset(pigX + 3.dp.toPx(), pigY - 3.dp.toPx()), Size(7.dp.toPx(), 3.2.dp.toPx()))

            drawCircle(ink, radius = 1.6.dp.toPx(), center = Offset(pigX + 20.dp.toPx(), pigY - 1.dp.toPx()))
            drawCircle(ink, radius = 1.6.dp.toPx(), center = Offset(pigX + 24.dp.toPx(), pigY - 1.dp.toPx()))

            val sparkle = Color(0xFFFFF3B0)
            drawCircle(sparkle, radius = 2.4.dp.toPx(), center = Offset(pigX + 28.dp.toPx(), pigY - 16.dp.toPx()))
            drawCircle(sparkle, radius = 1.8.dp.toPx(), center = Offset(pigX - 24.dp.toPx(), pigY - 10.dp.toPx()))
        } else {
            drawOval(pigPink, Offset(pigX - 16.dp.toPx(), pigY - 14.dp.toPx()), Size(32.dp.toPx(), 25.dp.toPx()))
            drawRoundRect(pigPink, Offset(pigX + 8.dp.toPx(), pigY - 9.dp.toPx()), Size(18.dp.toPx(), 12.dp.toPx()), CornerRadius(6.dp.toPx(), 6.dp.toPx()))
            drawOval(pigPink, Offset(pigX - 16.dp.toPx(), pigY - 14.dp.toPx()), Size(32.dp.toPx(), 25.dp.toPx()))
            drawOval(ink, Offset(pigX - 16.dp.toPx(), pigY - 14.dp.toPx()), Size(32.dp.toPx(), 25.dp.toPx()), style = Stroke(1.8.dp.toPx()))
            drawRoundRect(ink, Offset(pigX + 8.dp.toPx(), pigY - 9.dp.toPx()), Size(18.dp.toPx(), 12.dp.toPx()), CornerRadius(6.dp.toPx(), 6.dp.toPx()), style = Stroke(1.8.dp.toPx()))

            drawCircle(pigShade, radius = 1.7.dp.toPx(), center = Offset(pigX + 19.dp.toPx(), pigY - 3.dp.toPx()))
            drawCircle(pigShade, radius = 1.7.dp.toPx(), center = Offset(pigX + 23.dp.toPx(), pigY - 3.dp.toPx()))
            drawCircle(cheekRose.copy(alpha = 0.55f), radius = 3.5.dp.toPx(), center = Offset(pigX - 6.dp.toPx(), pigY + 4.dp.toPx()))

            drawCircle(Color.White, radius = 3.8.dp.toPx(), center = Offset(pigX - 5.dp.toPx(), pigY - 5.dp.toPx()))
            drawCircle(Color.White, radius = 3.8.dp.toPx(), center = Offset(pigX + 6.dp.toPx(), pigY - 5.dp.toPx()))
            drawCircle(ink, radius = 2.1.dp.toPx(), center = Offset(pigX - 4.5.dp.toPx(), pigY - 5.dp.toPx()))
            drawCircle(ink, radius = 2.1.dp.toPx(), center = Offset(pigX + 6.5.dp.toPx(), pigY - 5.dp.toPx()))

            if (crewMood == CrewMood.THREAT || crewMood == CrewMood.SAVINGS_FLEX_GUN) {
                drawLine(ink, Offset(pigX - 10.dp.toPx(), pigY - 10.dp.toPx()), Offset(pigX - 1.dp.toPx(), pigY - 7.dp.toPx()), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(ink, Offset(pigX + 11.dp.toPx(), pigY - 10.dp.toPx()), Offset(pigX + 2.dp.toPx(), pigY - 7.dp.toPx()), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
            }

            if (crewMood == CrewMood.THREAT) {
                drawLine(ink, Offset(pigX - 6.dp.toPx(), pigY + 7.dp.toPx()), Offset(pigX + 5.dp.toPx(), pigY + 7.dp.toPx()), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
            } else {
                drawArc(ink, 0f, 180f, false, Offset(pigX - 7.dp.toPx(), pigY + 4.dp.toPx()), Size(13.dp.toPx(), 6.dp.toPx()), style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
            }
        }

        // Trotters / Gun props
        when (crewMood) {
            CrewMood.NORMAL, CrewMood.SAVINGS_FINISH -> {
                drawCircle(pigPink, radius = 4.2.dp.toPx(), center = Offset(pigX - 9.dp.toPx(), deckY - 1.dp.toPx()))
                drawCircle(pigPink, radius = 4.2.dp.toPx(), center = Offset(pigX + 9.dp.toPx(), deckY - 1.dp.toPx()))
                drawCircle(ink, radius = 4.2.dp.toPx(), center = Offset(pigX - 9.dp.toPx(), deckY - 1.dp.toPx()), style = Stroke(1.4.dp.toPx()))
                drawCircle(ink, radius = 4.2.dp.toPx(), center = Offset(pigX + 9.dp.toPx(), deckY - 1.dp.toPx()), style = Stroke(1.4.dp.toPx()))
            }
            CrewMood.THREAT -> {
                drawCircle(pigPink, radius = 4.2.dp.toPx(), center = Offset(pigX - 9.dp.toPx(), deckY - 1.dp.toPx()))
                drawCartoonPistol(origin = Offset(pigX + 12.dp.toPx(), pigY + 8.dp.toPx()), angleDeg = -8f - recoil * 12f, ink = ink)
                drawCircle(pigPink, radius = 4.2.dp.toPx(), center = Offset(pigX + 13.dp.toPx(), pigY + 9.dp.toPx()))
            }
            CrewMood.SAVINGS_FLEX_GUN -> {
                drawCartoonPistol(origin = Offset(pigX + 13.dp.toPx(), pigY + 2.dp.toPx()), angleDeg = -58f - recoil * 14f, ink = ink)
                drawCircle(pigPink, radius = 4.2.dp.toPx(), center = Offset(pigX + 13.dp.toPx(), pigY + 5.dp.toPx()))
                drawCircle(pigPink, radius = 4.2.dp.toPx(), center = Offset(pigX - 10.dp.toPx(), pigY + 4.dp.toPx()))
            }
            CrewMood.SAVINGS_THROW_GUN -> {
                drawCircle(pigPink, radius = 4.2.dp.toPx(), center = Offset(pigX - 9.dp.toPx(), deckY - 1.dp.toPx()))
                drawCircle(pigPink, radius = 4.2.dp.toPx(), center = Offset(pigX + 14.dp.toPx(), pigY + 2.dp.toPx()))
            }
        }
    }

    private fun DrawScope.drawCartoonPistol(origin: Offset, angleDeg: Float, ink: Color) {
        rotate(degrees = angleDeg, pivot = origin) {
            drawRoundRect(
                color = Color(0xFF4A5560),
                topLeft = Offset(origin.x, origin.y - 5.dp.toPx()),
                size = Size(18.dp.toPx(), 6.5.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
            )
            val grip = Path().apply {
                moveTo(origin.x + 1.dp.toPx(), origin.y + 1.dp.toPx())
                lineTo(origin.x + 7.dp.toPx(), origin.y + 1.dp.toPx())
                lineTo(origin.x + 5.dp.toPx(), origin.y + 10.dp.toPx())
                lineTo(origin.x - 1.dp.toPx(), origin.y + 9.dp.toPx())
                close()
            }
            drawPath(grip, Color(0xFF7B4B2A))
            drawRoundRect(ink, Offset(origin.x, origin.y - 5.dp.toPx()), Size(18.dp.toPx(), 6.5.dp.toPx()), CornerRadius(2.dp.toPx(), 2.dp.toPx()), style = Stroke(1.6.dp.toPx()))
            drawPath(grip, ink, style = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Thermometer(fraction: Float, c: Palette, modifier: Modifier = Modifier) {
        val animated by animateFloatAsState(fraction, tween(600), label = "thermo")
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(28.dp).height(170.dp).clip(RoundedCornerShape(14.dp)).background(c.card)) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .fillMaxHeight(animated.coerceAtLeast(0.03f))
                    .background(c.accent, RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)))
            }
            Box(Modifier.offset(y = (-12).dp).size(22.dp).clip(CircleShape).background(c.accent)
                .border(4.dp, c.bg, CircleShape))
            Spacer(Modifier.height(6.dp))
            Text("Month\nfuel left", fontSize = 11.sp, color = c.sub, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }

    @Composable
    fun DayDial(daysLeft: Int, totalDays: Int, c: Palette) {
        val frac = (daysLeft.toFloat() / totalDays.toFloat()).coerceIn(0f, 1f)
        val animated by animateFloatAsState(frac, tween(600), label = "dial")
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 7.dp.toPx()
                drawArc(c.divider, 0f, 360f, false, style = Stroke(stroke), size = Size(size.width - stroke, size.height - stroke),
                    topLeft = Offset(stroke / 2, stroke / 2))
                drawArc(c.gold, -90f, 360f * animated, false, style = Stroke(stroke, cap = StrokeCap.Round),
                    size = Size(size.width - stroke, size.height - stroke),
                    topLeft = Offset(stroke / 2, stroke / 2))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$daysLeft", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.text)
                Text("days", fontSize = 9.sp, color = c.sub)
            }
        }
    }

    @Composable
    fun Entry(c: Palette, title: String, needsName: Boolean, chips: List<String>, close: () -> Unit, done: (String, Long) -> Unit) {
        var amount by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        val value = amount.toLongOrNull() ?: 0
        AlertDialog(close,
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(amount, { v -> amount = v.filter { it.isDigit() }.take(10) },
                        label = { Text("Amount (Rs)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    if (needsName) {
                        OutlinedTextField(name, { name = it }, label = { Text("What is it for?") }, singleLine = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            chips.forEach { ch -> SuggestionChip({ name = ch }, { Text(ch) }) }
                        }
                    }
                }
            },
            confirmButton = {
                Button({ done(name.trim(), value) }, enabled = value > 0 && (!needsName || name.isNotBlank())) { Text("Save") }
            },
            dismissButton = { TextButton(close) { Text("Cancel") } })
    }

    @Composable
    fun SavingsEntry(c: Palette, current: Long, close: () -> Unit, onAdd: (Long) -> Unit, onSubtract: (Long) -> Unit) {
        var amount by remember { mutableStateOf("") }
        val value = amount.toLongOrNull() ?: 0
        AlertDialog(close,
            title = { Text("Savings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Current savings: ${rs(current)}", fontSize = 13.sp, color = c.sub)
                    OutlinedTextField(amount, { v -> amount = v.filter { it.isDigit() }.take(10) },
                        label = { Text("Amount (Rs)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton({ onSubtract((current - value).coerceAtLeast(0)) }, enabled = value > 0) { Text("− Subtract", color = c.coral) }
                    Button({ onAdd(current + value) }, enabled = value > 0) { Text("+ Add") }
                }
            },
            dismissButton = { TextButton(close) { Text("Close") } })
    }
}
