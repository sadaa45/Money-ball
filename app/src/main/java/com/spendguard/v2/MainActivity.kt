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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlin.random.Random
import kotlin.math.ceil
import kotlin.math.sin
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
                .putLong("savings", savings).putBoolean("dark", dark).apply()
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
                Screen(c, items, { items = it; save() }, savings, { savings = it; save() },
                    dark, { dark = !dark; save() })
            }
        }
    }

    @Composable
    fun Screen(
        c: Palette, items: List<Item>, setItems: (List<Item>) -> Unit,
        savings: Long, setSavings: (Long) -> Unit,
        dark: Boolean, toggleDark: () -> Unit
    ) {
        var tab by remember { mutableIntStateOf(0) }
        var adding by remember { mutableStateOf(false) }
        var savingsOpen by remember { mutableStateOf(false) }
        var deleting by remember { mutableStateOf<Item?>(null) }
        var surgeSignal by remember { mutableIntStateOf(0) }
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

                // ---- Fixed header: title, theme/savings buttons, add-expense button ----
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

                // ---- Fixed footer: ocean + boat ----
                OceanScene(c, fraction, surgeSignal, Modifier.fillMaxWidth())
            }
        }

        if (adding) Entry(c, if (bills) "Reserve money" else "Add expense", true,
            if (bills) listOf("Gym fee", "Extras", "Savings") else listOf("Food", "Transport", "Internet"),
            { adding = false }) { name, amount ->
            setItems(items + Item(System.currentTimeMillis(), name, amount, bills)); adding = false
        }
        if (savingsOpen) SavingsEntry(c, savings, { savingsOpen = false },
            onAdd = { newValue -> setSavings(newValue); surgeSignal++; savingsOpen = false },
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

    // ---------- Ocean + boat animation ----------
    @Composable
    fun OceanScene(c: Palette, fishFraction: Float, surgeSignal: Int, modifier: Modifier = Modifier) {
        val infinite = rememberInfiniteTransition(label = "ocean")

        val boatProgress by infinite.animateFloat(
            initialValue = -0.18f, targetValue = 1.18f,
            animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart),
            label = "boatProgress"
        )
        val bobPhase by infinite.animateFloat(
            initialValue = 0f, targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
            label = "bob"
        )
        val wavePhase by infinite.animateFloat(
            initialValue = 0f, targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart),
            label = "wave"
        )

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

        val maxFish = 5
        val fishCount = ceil((fishFraction.coerceIn(0f, 1f)) * maxFish).toInt().coerceIn(0, maxFish)

        Box(modifier.height(140.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val waterLine = h * 0.45f

                drawRect(c.bg, size = Size(w, waterLine))
                drawRect(
                    Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.55f), c.accent.copy(alpha = 0.9f))),
                    topLeft = Offset(0f, waterLine), size = Size(w, h - waterLine)
                )

                val baseAmp = 4.dp.toPx() + bigWave.value * 16.dp.toPx()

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
                wave(baseAmp * 0.6f, wavePhase + 1.5f, 12.dp.toPx(), 0.5f)
                wave(baseAmp, wavePhase, 0f, 0.95f)

                val boatX = boatProgress * w
                val bob = sin(bobPhase) * 4.dp.toPx()
                val lift = bigWave.value * 14.dp.toPx()
                val boatY = waterLine - 4.dp.toPx() + bob - lift
                val tilt = bigWave.value * 12f

                val fishSpacing = 22.dp.toPx()
                for (i in 1..fishCount) {
                    val fx = boatX - 36.dp.toPx() - (i * fishSpacing)
                    if (fx < -20f || fx > w + 20f) continue
                    val fy = waterLine + sin(bobPhase + i).toFloat() * 3.dp.toPx() + 6.dp.toPx()
                    val fish = Path().apply {
                        moveTo(fx, fy)
                        quadraticBezierTo(fx + 8.dp.toPx(), fy - 5.dp.toPx(), fx + 16.dp.toPx(), fy)
                        quadraticBezierTo(fx + 8.dp.toPx(), fy + 5.dp.toPx(), fx, fy)
                        close()
                        moveTo(fx, fy)
                        lineTo(fx - 5.dp.toPx(), fy - 4.dp.toPx())
                        lineTo(fx - 5.dp.toPx(), fy + 4.dp.toPx())
                        close()
                    }
                    drawPath(fish, c.gold.copy(alpha = 0.9f))
                }

                rotate(degrees = tilt, pivot = Offset(boatX, boatY)) {
                    translate(left = boatX - 30.dp.toPx(), top = boatY - 36.dp.toPx()) {
                        val hull = Path().apply {
                            moveTo(6f, 42f); lineTo(54f, 42f); lineTo(46f, 56f); lineTo(14f, 56f); close()
                        }
                        drawPath(hull, Color(0xFF8B5A2B))
                        drawLine(Color(0xFF5C3A1E), Offset(30f, 42f), Offset(30f, 6f), strokeWidth = 3f)
                        val sail = Path().apply {
                            moveTo(30f, 8f); lineTo(30f, 38f); lineTo(8f, 32f); close()
                        }
                        drawPath(sail, Color.White)
                        drawCircle(Color.White, radius = 10f, center = Offset(30f, 36f))
                        drawCircle(Color(0xFFCFEAF9), radius = 3.2f, center = Offset(23f, 28f))
                        drawCircle(Color(0xFFCFEAF9), radius = 3.2f, center = Offset(37f, 28f))
                        drawCircle(Color(0xFF1A1E21), radius = 1.4f, center = Offset(26.5f, 35f))
                        drawCircle(Color(0xFF1A1E21), radius = 1.4f, center = Offset(33.5f, 35f))
                    }
                }
            }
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
