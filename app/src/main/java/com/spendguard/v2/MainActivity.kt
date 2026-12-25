package com.spendguard.v2

import android.graphics.Paint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.floor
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
const val CAR_LOOP_MS = 11500L

enum class PixelCarModel(
    val shortName: String,
    val body: Color,
    val shade: Color,
    val highlight: Color,
    val wheelColor: Color,
    val accentLight: Color,
    val hasBigWing: Boolean,
    val quadExhaust: Boolean,
    val animeLivery: Boolean = false,
    val hasMSTripes: Boolean = false
) {
    S15_LIVERY(
        shortName = "S15", body = Color(0xFFF4F6F8), shade = Color(0xFFC6CFD8),
        highlight = Color(0xFFFFFFFF), wheelColor = Color(0xFF7FD92B), accentLight = Color(0xFFE8F6FF),
        hasBigWing = true, quadExhaust = false, animeLivery = true
    ),
    GTR_R34(
        shortName = "R34", body = Color(0xFF1D6FE5), shade = Color(0xFF113F8A),
        highlight = Color(0xFF6EB2FF), wheelColor = Color(0xFFD8E0E8), accentLight = Color(0xFFDFF4FF),
        hasBigWing = true, quadExhaust = false
    ),
    BMW_E46(
        shortName = "E46", body = Color(0xFF5D7B9B), shade = Color(0xFF33475E),
        highlight = Color(0xFFA7C2DC), wheelColor = Color(0xFFC6D0DA), accentLight = Color(0xFFFFF3C4),
        hasBigWing = false, quadExhaust = false
    ),
    BMW_M3(
        shortName = "M3", body = Color(0xFF2AA3C6), shade = Color(0xFF165B73),
        highlight = Color(0xFF8BE2FA), wheelColor = Color(0xFFE4E9EE), accentLight = Color(0xFFFFFFFF),
        hasBigWing = true, quadExhaust = true, hasMSTripes = true
    ),
    BMW_M5(
        shortName = "M5", body = Color(0xFF3B4352), shade = Color(0xFF1F242E),
        highlight = Color(0xFF8592A6), wheelColor = Color(0xFFB5C0CC), accentLight = Color(0xFFE8F4FF),
        hasBigWing = false, quadExhaust = true, hasMSTripes = true
    ),
    FERRARI_F40(
        shortName = "F40", body = Color(0xFFE02B2B), shade = Color(0xFF8F1212),
        highlight = Color(0xFFFF7A7A), wheelColor = Color(0xFFD5DCE4), accentLight = Color(0xFFFFF0A8),
        hasBigWing = true, quadExhaust = true
    ),
    HONDA_NSX(
        shortName = "NSX", body = Color(0xFFE8EDF2), shade = Color(0xFF9AA7B5),
        highlight = Color(0xFFFFFFFF), wheelColor = Color(0xFFE3B23C), accentLight = Color(0xFFFFF6D6),
        hasBigWing = true, quadExhaust = false
    ),
    SUPRA_MK4(
        shortName = "SUPRA", body = Color(0xFFD6362E), shade = Color(0xFF821914),
        highlight = Color(0xFFFF857A), wheelColor = Color(0xFFCFD8E3), accentLight = Color(0xFFEAF7FF),
        hasBigWing = true, quadExhaust = false
    )
}

enum class CarMood { CRUISE, EXPENSE_REV, SAVINGS_BOOST }
enum class PendingReaction { NONE, EXPENSE, SAVINGS }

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
        val models = PixelCarModel.values()
        var carIndex by remember { mutableIntStateOf(prefs.getInt("carIndex", 0).coerceIn(0, models.lastIndex)) }
        val c = if (dark) DarkPalette else LightPalette

        var month by remember { mutableStateOf(prefs.getString("month", null) ?: now("yyyy-MM")) }
        var budget by remember { mutableLongStateOf(prefs.getLong("budget", MONTHLY_BUDGET)) }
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
                .putLong("budget", budget).putLong("savings", savings)
                .putBoolean("dark", dark).putInt("carIndex", carIndex).apply()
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
                val nextIndex = (carIndex + 1) % models.size
                Screen(
                    c = c, items = items, setItems = { items = it; save() },
                    budget = budget, setBudget = { budget = it; save() },
                    savings = savings, setSavings = { savings = it; save() },
                    dark = dark, toggleDark = { dark = !dark; save() },
                    carModel = models[carIndex], nextCarModel = models[nextIndex],
                    cycleCar = { carIndex = nextIndex; save() }
                )
            }
        }
    }

    @Composable
    fun PopSurface(
        onClick: () -> Unit, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp),
        color: Color = Color.Unspecified, border: BorderStroke? = null, pressedScale: Float = 0.94f,
        content: @Composable BoxScope.() -> Unit
    ) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) pressedScale else 1f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "popScale"
        )
        Surface(
            onClick = onClick,
            modifier = modifier.graphicsLayer { scaleX = scale; scaleY = scale },
            shape = shape,
            color = if (color == Color.Unspecified) MaterialTheme.colorScheme.surface else color,
            border = border, interactionSource = interaction
        ) {
            Box(contentAlignment = Alignment.Center, content = content)
        }
    }

    @Composable
    fun Screen(
        c: Palette, items: List<Item>, setItems: (List<Item>) -> Unit,
        budget: Long, setBudget: (Long) -> Unit,
        savings: Long, setSavings: (Long) -> Unit,
        dark: Boolean, toggleDark: () -> Unit,
        carModel: PixelCarModel, nextCarModel: PixelCarModel, cycleCar: () -> Unit
    ) {
        var tab by remember { mutableIntStateOf(0) }
        var adding by remember { mutableStateOf(false) }
        var budgetOpen by remember { mutableStateOf(false) }
        var savingsOpen by remember { mutableStateOf(false) }
        var deleting by remember { mutableStateOf<Item?>(null) }
        var surgeSignal by remember { mutableIntStateOf(0) }

        var pendingReaction by remember { mutableStateOf(PendingReaction.NONE) }
        var activeReaction by remember { mutableStateOf(PendingReaction.NONE) }
        var reactionCycle by remember { mutableIntStateOf(0) }
        var carMood by remember { mutableStateOf(CarMood.CRUISE) }
        var carCycleProgress by remember { mutableFloatStateOf(0f) }

        LaunchedEffect(pendingReaction, carCycleProgress) {
            if (pendingReaction == PendingReaction.NONE) return@LaunchedEffect
            val nearEnd = carCycleProgress > 0.85f
            val canStartNow = !nearEnd && (carCycleProgress >= 0.15f || activeReaction == PendingReaction.NONE)
            if (canStartNow) {
                activeReaction = pendingReaction
                pendingReaction = PendingReaction.NONE
                reactionCycle++
            }
        }
        LaunchedEffect(reactionCycle) {
            if (reactionCycle == 0 || activeReaction == PendingReaction.NONE) return@LaunchedEffect
            when (activeReaction) {
                PendingReaction.EXPENSE -> { carMood = CarMood.EXPENSE_REV; delay(CAR_LOOP_MS); carMood = CarMood.CRUISE; activeReaction = PendingReaction.NONE }
                PendingReaction.SAVINGS -> { carMood = CarMood.SAVINGS_BOOST; delay(CAR_LOOP_MS); carMood = CarMood.CRUISE; activeReaction = PendingReaction.NONE }
                PendingReaction.NONE -> Unit
            }
        }

        val bills = tab == 1
        val spent = items.filter { !it.bill }.sumOf { it.amount }
        val reserved = items.filter { it.bill }.sumOf { it.amount }
        val free = budget - spent - reserved
        val cal = Calendar.getInstance()
        val totalDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val daysLeft = totalDays - cal.get(Calendar.DAY_OF_MONTH) + 1
        val fraction = if (budget > 0L) (free.toFloat() / budget.toFloat()).coerceIn(0f, 1f) else 0f

        // ---- Scroll-driven reveal ----
        val listState = rememberLazyListState()
        val fadeDistancePx = with(LocalDensity.current) { 220.dp.toPx() }
        val rawProgress by remember {
            derivedStateOf {
                if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / fadeDistancePx).coerceIn(0f, 1f)
            }
        }
        val contentReveal by animateFloatAsState(rawProgress, tween(260), label = "contentReveal")
        val buttonAlpha by animateFloatAsState(1f - rawProgress, tween(260), label = "buttonFade")

        Box(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(Modifier.fillMaxSize()) {

                // ---- Fixed header ----
                Column(Modifier.padding(24.dp, 20.dp, 24.dp, 0.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PopSurface(
                                onClick = { budgetOpen = true }, shape = RoundedCornerShape(10.dp),
                                color = c.card, border = BorderStroke(1.dp, c.divider), pressedScale = 0.92f
                            ) {
                                Text("Budget · ${rs(budget)}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                    color = c.accent, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                            Text(now("MMMM yyyy"), fontSize = 13.sp, color = c.sub)
                            Text("SpendGuard", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = c.text)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            PopSurface(onClick = { savingsOpen = true }, modifier = Modifier.size(40.dp),
                                shape = CircleShape, color = c.gold, pressedScale = 0.88f) { Text("🪙", fontSize = 18.sp) }
                            PopSurface(onClick = toggleDark, modifier = Modifier.size(40.dp),
                                shape = CircleShape, color = c.card, pressedScale = 0.88f) { Text(if (dark) "☀" else "🌙", fontSize = 18.sp) }
                            PopSurface(
                                onClick = cycleCar, modifier = Modifier.height(40.dp), shape = RoundedCornerShape(20.dp),
                                color = c.card, border = BorderStroke(1.dp, nextCarModel.highlight.copy(alpha = 0.65f)), pressedScale = 0.92f
                            ) {
                                Row(modifier = Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text("🚗", fontSize = 15.sp)
                                    Text(nextCarModel.shortName, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c.text)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    PopSurface(
                        onClick = { adding = true },
                        modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = buttonAlpha },
                        shape = RoundedCornerShape(16.dp),
                        color = if (bills) c.gold else c.accent,
                        pressedScale = 0.97f
                    ) {
                        Box(Modifier.padding(0.dp, 14.dp), contentAlignment = Alignment.Center) {
                            Text(if (bills) "+ Reserve money" else "+ Add expense",
                                fontWeight = FontWeight.Bold, fontSize = 14.sp, color = c.onAccent)
                        }
                    }
                }

                // ---- Scrollable middle (fades in from behind as you scroll) ----
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    state = listState,
                    contentPadding = PaddingValues(24.dp, 18.dp, 24.dp, 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Column(Modifier.graphicsLayer {
                            alpha = contentReveal
                            translationY = (1f - contentReveal) * 36.dp.toPx()
                        }) {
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
                            }
                            Spacer(Modifier.height(20.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                PillTab("Spending", tab == 0, c) { tab = 0 }
                                PillTab("Reserved bills", tab == 1, c) { tab = 1 }
                            }
                            Spacer(Modifier.height(16.dp))
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                PixelRpmGauge(spent = spent, c = c)
                            }
                            Spacer(Modifier.height(14.dp))
                        }
                    }
                    val shown = items.filter { it.bill == bills }.reversed()
                    if (shown.isEmpty()) item {
                        Text(if (bills) "Add your gym fee, extras or savings to set that money aside."
                            else "Nothing spent yet. Add your first expense.",
                            Modifier.padding(4.dp, 12.dp).graphicsLayer {
                                alpha = contentReveal; translationY = (1f - contentReveal) * 36.dp.toPx()
                            }, color = c.sub, fontSize = 13.sp)
                    }
                    items(shown, key = { it.id }) { x ->
                        Row(
                            Modifier.fillMaxWidth()
                                .graphicsLayer { alpha = contentReveal; translationY = (1f - contentReveal) * 36.dp.toPx() }
                                .clip(RoundedCornerShape(14.dp)).background(c.card)
                                .clickable { deleting = x }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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

                // ---- Fixed footer: Ridge + Guardrail + Road + Bouncing Pixel Cars ----
                PixelHighwayScene(
                    c = c, carModel = carModel, surgeSignal = surgeSignal, carMood = carMood,
                    onCycleProgress = { carCycleProgress = it }, modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (adding) Entry(c, if (bills) "Reserve money" else "Add expense", true,
            if (bills) listOf("Gym fee", "Extras", "Savings") else listOf("Food", "Transport", "Internet"),
            { adding = false }) { name, amount ->
            setItems(items + Item(System.currentTimeMillis(), name, amount, bills))
            if (!bills) pendingReaction = PendingReaction.EXPENSE
            adding = false
        }
        if (budgetOpen) BudgetEntry(
            c = c, current = budget, close = { budgetOpen = false },
            onAdd = { newValue -> setBudget(newValue); budgetOpen = false },
            onSubtract = { newValue -> setBudget(newValue); budgetOpen = false },
            onReset = { setBudget(MONTHLY_BUDGET); budgetOpen = false }
        )
        if (savingsOpen) SavingsEntry(c, savings, { savingsOpen = false },
            onAdd = { newValue -> setSavings(newValue); surgeSignal++; pendingReaction = PendingReaction.SAVINGS; savingsOpen = false },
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

    // ---------- Circular pixel RPM-style spend gauge, with metallic bezel and printed numbers ----------
    @Composable
    fun PixelRpmGauge(spent: Long, c: Palette, modifier: Modifier = Modifier) {
        val animatedSpent by animateFloatAsState(
            targetValue = spent.coerceAtLeast(0L).toFloat(), animationSpec = tween(450), label = "rpmSpend"
        )
        val maxScale = 9000f
        val startAngle = 135f
        val sweep = 270f

        Box(modifier.size(148.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val px = 2.5.dp.toPx()
                val center = Offset(size.width / 2f, size.height / 2f)
                val outerR = size.width / 2f - 4.dp.toPx()
                val bezelThickness = 12.dp.toPx()
                val radius = outerR - bezelThickness

                // metallic casing
                drawCircle(Color(0xFF3A3F45), radius = outerR, center = center)
                drawCircle(
                    Brush.sweepGradient(
                        listOf(Color(0xFF6B7178), Color(0xFFB8BEC4), Color(0xFF888E95), Color(0xFFDADEE2), Color(0xFF6B7178)),
                        center = center
                    ),
                    radius = outerR, center = center, style = Stroke(bezelThickness)
                )
                drawCircle(Color(0xFF15171A), radius = outerR - bezelThickness - 1.dp.toPx(), center = center, style = Stroke(2.dp.toPx()))
                drawCircle(c.bg, radius = outerR - bezelThickness - 2.dp.toPx(), center = center)

                fun angleFor(value: Float) = Math.toRadians((startAngle + (value / maxScale) * sweep).toDouble())

                // redline band 7k-9k
                var rv = 7000f
                while (rv <= 9000f) {
                    val ang = angleFor(rv)
                    val bx = center.x + (radius - 2.dp.toPx()) * cos(ang).toFloat()
                    val by = center.y + (radius - 2.dp.toPx()) * sin(ang).toFloat()
                    drawPxRect(bx - px, by - px, px * 2, px * 2, Color(0xFFFF3B30).copy(alpha = 0.55f), px)
                    rv += 120f
                }

                // tick marks + printed integer labels (0..9)
                val labelPaint = Paint().apply {
                    isAntiAlias = true
                    textAlign = Paint.Align.CENTER
                    textSize = 15.sp.toPx()
                    isFakeBoldText = true
                }
                for (k in 0..9) {
                    val value = k * 1000f
                    val ang = angleFor(value)
                    val tickColor = if (k >= 7) Color(0xFFFF3B30) else c.sub
                    val innerR = radius - 10.dp.toPx()
                    val x2 = center.x + radius * cos(ang).toFloat()
                    val y2 = center.y + radius * sin(ang).toFloat()
                    val x1 = center.x + innerR * cos(ang).toFloat()
                    val y1 = center.y + innerR * sin(ang).toFloat()
                    drawPxRect(x1 - px / 2, y1 - px / 2, px * 1.4f, px * 1.4f, tickColor, px)
                    drawPxRect(x2 - px / 2, y2 - px / 2, px * 1.4f, px * 1.4f, tickColor, px)

                    // printed number, further inside the ticks
                    val labelR = radius - 26.dp.toPx()
                    val lx = center.x + labelR * cos(ang).toFloat()
                    val ly = center.y + labelR * sin(ang).toFloat()
                    labelPaint.color = (if (k >= 7) Color(0xFFFF3B30) else c.text).toArgb()
                    drawContext.canvas.nativeCanvas.drawText(
                        "$k", lx, ly + labelPaint.textSize / 3f, labelPaint
                    )
                }

                // needle
                val clamped = animatedSpent.coerceIn(0f, maxScale)
                val needleAngle = angleFor(clamped)
                val needleLen = radius - 40.dp.toPx()
                val nx = center.x + needleLen * cos(needleAngle).toFloat()
                val ny = center.y + needleLen * sin(needleAngle).toFloat()
                val needleColor = if (clamped >= 7000f) Color(0xFFFF3B30) else c.accent

                var t = 0f
                while (t <= 1f) {
                    val px2 = center.x + (nx - center.x) * t
                    val py2 = center.y + (ny - center.y) * t
                    drawPxRect(px2 - px, py2 - px, px * 2, px * 2, needleColor, px)
                    t += 0.08f
                }
                drawPxRect(center.x - px * 1.5f, center.y - px * 1.5f, px * 3, px * 3, needleColor, px)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Spacer(Modifier.height(42.dp))
                Text(
                    "${(animatedSpent / 1000f).let { String.format("%.1f", it) }}k",
                    fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    color = if (animatedSpent >= 7000f) Color(0xFFFF3B30) else c.text
                )
                Text("spent", fontSize = 9.sp, color = c.sub)
            }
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
        PopSurface(
            onClick = onClick, shape = RoundedCornerShape(10.dp),
            color = if (selected) c.accent else Color.Transparent, pressedScale = 0.93f
        ) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                color = if (selected) c.onAccent else c.sub, modifier = Modifier.padding(16.dp, 8.dp))
        }
    }

    // ---------- Highway Scene ----------
    @Composable
    fun PixelHighwayScene(
        c: Palette, carModel: PixelCarModel, surgeSignal: Int, carMood: CarMood,
        onCycleProgress: (Float) -> Unit, modifier: Modifier = Modifier
    ) {
        val infinite = rememberInfiniteTransition(label = "highway")
        val cycleProgress by infinite.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(CAR_LOOP_MS.toInt(), easing = LinearEasing), RepeatMode.Restart),
            label = "cycleProgress"
        )
        LaunchedEffect(cycleProgress) { onCycleProgress(cycleProgress) }

        val roadScroll by infinite.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(820, easing = LinearEasing), RepeatMode.Restart),
            label = "roadScroll"
        )
        val revBounce by infinite.animateFloat(
            initialValue = 0f, targetValue = (2 * Math.PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(240, easing = LinearEasing), RepeatMode.Restart),
            label = "revBounce"
        )

        val boostFlash = remember { Animatable(0f) }
        LaunchedEffect(surgeSignal) {
            if (surgeSignal > 0) {
                boostFlash.snapTo(1f)
                boostFlash.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
            }
        }

        Box(modifier.height(152.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val px = 3.dp.toPx()

                val ridgeTop = h * 0.14f
                val railTop = h * 0.27f
                val roadTop = h * 0.46f

                drawRect(c.bg, topLeft = Offset.Zero, size = Size(w, ridgeTop))
                drawRect(Color(0xFF566078), topLeft = Offset(0f, ridgeTop), size = Size(w, railTop - ridgeTop + 4.dp.toPx()))

                val postSpan = 34.dp.toPx()
                val postShift = roadScroll * postSpan
                var pxPos = -postShift
                while (pxPos < w + postSpan) {
                    drawPxRect(pxPos, railTop, 6.dp.toPx(), roadTop - railTop + 2.dp.toPx(), Color(0xFF6E3B16), px)
                    pxPos += postSpan
                }
                drawPxRect(0f, railTop + 2.dp.toPx(), w, 11.dp.toPx(), Color(0xFFB56B24), px)
                drawPxRect(0f, railTop + 4.dp.toPx(), w, 3.dp.toPx(), Color(0xFFD9903E), px)

                drawRect(Color(0xFF2B3036), topLeft = Offset(0f, roadTop), size = Size(w, h - roadTop))
                drawPxRect(0f, roadTop, w, 4.dp.toPx(), Color(0xFFE9EEF2), px)

                val dashSpan = 76.dp.toPx()
                val dashShift = roadScroll * dashSpan
                val laneRows = listOf(
                    roadTop + (h - roadTop) * 0.25f, roadTop + (h - roadTop) * 0.56f, roadTop + (h - roadTop) * 0.82f
                )
                laneRows.forEachIndexed { rIdx, ly ->
                    var dx = -dashShift - rIdx * 22.dp.toPx()
                    while (dx < w + dashSpan) {
                        drawPxRect(dx, ly, 30.dp.toPx(), 4.dp.toPx(), Color(0xFFD5DCE4).copy(alpha = 0.68f), px)
                        dx += dashSpan
                    }
                }

                if (carMood == CarMood.SAVINGS_BOOST || boostFlash.value > 0.05f) {
                    val alpha = (if (carMood == CarMood.SAVINGS_BOOST) 0.42f else 0f) + boostFlash.value * 0.35f
                    for (s in 0..4) {
                        val sy = roadTop + 12.dp.toPx() + s * 14.dp.toPx()
                        val sx = w - ((roadScroll * 2.4f + s * 0.23f) % 1f) * (w + 150.dp.toPx())
                        drawPxRect(sx, sy, 52.dp.toPx(), 3.dp.toPx(), c.gold.copy(alpha = alpha), px)
                    }
                }

                val carW = 54 * px
                val travelStart = -carW - 16.dp.toPx()
                val travelEnd = w + 16.dp.toPx()
                val x = travelStart + cycleProgress * (travelEnd - travelStart)
                val bounce = when (carMood) {
                    CarMood.EXPENSE_REV -> sin(revBounce) * 2.4.dp.toPx()
                    CarMood.SAVINGS_BOOST -> sin(revBounce * 1.4f) * 1.6.dp.toPx()
                    CarMood.CRUISE -> sin(roadScroll * Math.PI * 4.0).toFloat() * 1.1.dp.toPx()
                }
                val y = roadTop + 5.dp.toPx() + bounce

                drawReferencePixelCar(model = carModel, mood = carMood, x = x, y = y, px = px, tick = roadScroll)
            }
        }
    }

    private fun DrawScope.drawPxRect(x: Float, y: Float, w: Float, h: Float, color: Color, px: Float) {
        val sx = floor(x / px) * px
        val sy = floor(y / px) * px
        val sw = (floor(w / px) * px).coerceAtLeast(px)
        val sh = (floor(h / px) * px).coerceAtLeast(px)
        drawRect(color = color, topLeft = Offset(sx, sy), size = Size(sw, sh))
    }

    private fun DrawScope.drawReferencePixelCar(model: PixelCarModel, mood: CarMood, x: Float, y: Float, px: Float, tick: Float) {
        val outline = Color(0xFF0B0E12)
        val glass = Color(0xFF1A222B)
        val glassGlint = Color(0xFF88B4D4)
        val tire = Color(0xFF121519)

        val exhaustY = y + 19 * px
        if (mood == CarMood.SAVINGS_BOOST) {
            val flameLen = (8 + ((tick * 16).toInt() % 5)) * px
            drawPxRect(x - flameLen, exhaustY - px, flameLen, 3 * px, Color(0xFFFFB703), px)
            drawPxRect(x - flameLen * 0.6f, exhaustY, flameLen * 0.6f, 2 * px, Color(0xFFFF595E), px)
        } else {
            val puffX = x - (4 + ((tick * 12).toInt() % 4)) * px
            drawPxRect(puffX, exhaustY, 3 * px, 2 * px, Color(0xFFD0D8E0).copy(alpha = 0.55f), px)
        }

        if (model.hasBigWing) {
            drawPxRect(x + 2 * px, y + 2 * px, 9 * px, 2 * px, outline, px)
            drawPxRect(x + 3 * px, y + 2 * px, 7 * px, px, model.highlight, px)
            drawPxRect(x + 6 * px, y + 4 * px, 2 * px, 6 * px, outline, px)
            drawPxRect(x + 9 * px, y + 5 * px, 2 * px, 5 * px, outline, px)
        }

        drawPxRect(x + 13 * px, y + 4 * px, 22 * px, 8 * px, outline, px)
        drawPxRect(x + 14 * px, y + 5 * px, 20 * px, 6 * px, model.body, px)
        drawPxRect(x + 16 * px, y + 6 * px, 7 * px, 5 * px, glass, px)
        drawPxRect(x + 24 * px, y + 6 * px, 9 * px, 5 * px, glass, px)
        drawPxRect(x + 21 * px, y + 6 * px, 4 * px, 4 * px, Color(0xFF9AA5B1), px)
        drawPxRect(x + 17 * px, y + 6 * px, 2 * px, px, glassGlint, px)
        drawPxRect(x + 26 * px, y + 6 * px, 3 * px, px, glassGlint, px)

        drawPxRect(x + 2 * px, y + 11 * px, 50 * px, 11 * px, outline, px)
        drawPxRect(x + 3 * px, y + 12 * px, 48 * px, 8 * px, model.body, px)

        if (model.animeLivery) {
            drawPxRect(x + 18 * px, y + 13 * px, 14 * px, 6 * px, Color(0xFFFF88B8), px)
            drawPxRect(x + 15 * px, y + 14 * px, 6 * px, 5 * px, Color(0xFFFFB5D2), px)
            drawPxRect(x + 24 * px, y + 12 * px, 10 * px, 4 * px, Color(0xFFFFD6E7), px)
        }

        drawPxRect(x + 36 * px, y + 12 * px, 14 * px, 2 * px, model.highlight, px)
        drawPxRect(x + 4 * px, y + 18 * px, 46 * px, 3 * px, model.shade, px)
        drawPxRect(x + 48 * px, y + 19 * px, 5 * px, 2 * px, outline, px)

        if (model.hasMSTripes) {
            drawPxRect(x + 38 * px, y + 14 * px, 2 * px, px, Color(0xFF00A8E8), px)
            drawPxRect(x + 40 * px, y + 14 * px, 2 * px, px, Color(0xFF3A4F9E), px)
            drawPxRect(x + 42 * px, y + 14 * px, 2 * px, px, Color(0xFFE63946), px)
        }

        val tailColor = if (mood == CarMood.EXPENSE_REV) Color(0xFFFF1A1A) else Color(0xFFC92A2A)
        drawPxRect(x + 3 * px, y + 13 * px, 4 * px, 3 * px, tailColor, px)
        drawPxRect(x + 47 * px, y + 13 * px, 4 * px, 3 * px, model.accentLight, px)
        drawPxRect(x + 49 * px, y + 14 * px, 2 * px, px, Color.White, px)
        drawPxRect(x + px, exhaustY, 2 * px, 2 * px, Color(0xFFD5DCE4), px)
        if (model.quadExhaust) drawPxRect(x + px, exhaustY - 2 * px, 2 * px, px, Color(0xFFD5DCE4), px)

        for (wheelX in listOf(x + 9 * px, x + 39 * px)) {
            drawPxRect(wheelX - px, y + 15 * px, 11 * px, 9 * px, outline, px)
            drawPxRect(wheelX, y + 16 * px, 9 * px, 8 * px, tire, px)
            drawPxRect(wheelX + 2 * px, y + 18 * px, 5 * px, 4 * px, model.wheelColor, px)
            val spokeX = wheelX + (2 + ((tick * 12).toInt() % 4)) * px
            drawPxRect(spokeX, y + 19 * px, px, 2 * px, outline, px)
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
            Box(Modifier.offset(y = (-12).dp).size(22.dp).clip(CircleShape).background(c.accent).border(4.dp, c.bg, CircleShape))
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
                drawArc(c.divider, 0f, 360f, false, style = Stroke(stroke),
                    size = Size(size.width - stroke, size.height - stroke), topLeft = Offset(stroke / 2, stroke / 2))
                drawArc(c.gold, -90f, 360f * animated, false, style = Stroke(stroke, cap = StrokeCap.Round),
                    size = Size(size.width - stroke, size.height - stroke), topLeft = Offset(stroke / 2, stroke / 2))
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
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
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
    fun BudgetEntry(c: Palette, current: Long, close: () -> Unit, onAdd: (Long) -> Unit, onSubtract: (Long) -> Unit, onReset: () -> Unit) {
        var amount by remember { mutableStateOf("") }
        val value = amount.toLongOrNull() ?: 0
        AlertDialog(close,
            title = { Text("Monthly Budget") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Current budget: ${rs(current)} (default ${rs(MONTHLY_BUDGET)})", fontSize = 13.sp, color = c.sub)
                    OutlinedTextField(amount, { v -> amount = v.filter { it.isDigit() }.take(10) },
                        label = { Text("Amount (Rs)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    TextButton(onClick = onReset, contentPadding = PaddingValues(0.dp)) {
                        Text("Reset to Rs 7,000", fontSize = 12.sp, color = c.accent)
                    }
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
