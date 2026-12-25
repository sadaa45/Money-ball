package com.spendguard.v2

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

val Pine = Color(0xFF0E241F)
val Leaf = Color(0xFF183A31)
val Mint = Color(0xFF7FE0B0)
val Gold = Color(0xFFF2B84B)
val Coral = Color(0xFFFF7B6B)
val Paper = Color(0xFFF1F6F2)

data class Item(val id: Long, val name: String, val amount: Long, val bill: Boolean, val paid: Boolean = false)

fun rs(n: Long) = "Rs %,d".format(n)
fun now(pattern: String, time: Long = System.currentTimeMillis()): String =
    SimpleDateFormat(pattern, Locale.US).format(Date(time))

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Mint, onPrimary = Pine,
                background = Pine, surface = Leaf, onSurface = Paper, onBackground = Paper)) {
                Surface(Modifier.fillMaxSize()) { App() }
            }
        }
    }

    @Composable
    fun App() {
        val prefs = remember { getSharedPreferences("money", MODE_PRIVATE) }
        var budget by remember { mutableLongStateOf(prefs.getLong("budget", 0)) }
        var month by remember { mutableStateOf(prefs.getString("month", null) ?: now("yyyy-MM")) }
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
            prefs.edit().putLong("budget", budget).putString("month", month).putString("items", a.toString()).apply()
        }
        // New month: clear spending, keep bills as unpaid, ask for new money
        LaunchedEffect(Unit) {
            if (month != now("yyyy-MM")) {
                month = now("yyyy-MM"); budget = 0
                items = items.filter { it.bill }.map { it.copy(paid = false) }
            }
            save()
        }

        var tab by remember { mutableIntStateOf(0) }
        var adding by remember { mutableStateOf(false) }
        var editBudget by remember { mutableStateOf(false) }
        var deleting by remember { mutableStateOf<Item?>(null) }
        val bills = tab == 1
        val spent = items.filter { !it.bill }.sumOf { it.amount }
        val reserved = items.filter { it.bill }.sumOf { it.amount }
        val free = budget - spent - reserved
        val cal = Calendar.getInstance()
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH) - cal.get(Calendar.DAY_OF_MONTH) + 1

        Box(Modifier.fillMaxSize().systemBarsPadding()) {
            LazyColumn(contentPadding = PaddingValues(20.dp, 20.dp, 20.dp, 100.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(now("MMMM yyyy"), color = Mint)
                    Spacer(Modifier.height(16.dp))
                    Text("Free to spend")
                    Text(rs(free), fontSize = 48.sp, fontWeight = FontWeight.Black,
                        color = if (free < 0) Coral else Paper)
                    Text(if (budget == 0L) "Set this month's money to start"
                        else if (free < 0) "You are over budget"
                        else "${rs(free / days)} a day for $days days", color = Mint)
                    Spacer(Modifier.height(16.dp))
                    // One bar: red = spent, gold = reserved, green = free
                    Row(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(11.dp)).background(Leaf)) {
                        listOf(spent to Coral, reserved to Gold, free to Mint).forEach { (v, c) ->
                            if (v > 0) Box(Modifier.weight(v.toFloat()).fillMaxHeight().background(c))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween) {
                        Text("Spent ${rs(spent)}", color = Coral)
                        Text("Reserved ${rs(reserved)}", color = Gold)
                    }
                    TextButton({ editBudget = true }) { Text("Monthly money: ${rs(budget)}  (edit)") }
                    TabRow(tab, containerColor = Pine) {
                        listOf("Spending", "Reserved bills").forEachIndexed { i, t ->
                            Tab(tab == i, { tab = i }, text = { Text(t) })
                        }
                    }
                }
                val shown = items.filter { it.bill == bills }.reversed()
                if (shown.isEmpty()) item {
                    Text(if (bills) "Add your gym fee, extras or savings to set that money aside."
                        else "Nothing spent yet. Add your first expense.", Modifier.padding(12.dp))
                }
                items(shown, key = { it.id }) { x ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Leaf)
                        .clickable { deleting = x }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(x.name, fontWeight = FontWeight.Bold)
                            Text(if (!x.bill) now("d MMM, h:mm a", x.id) else if (x.paid) "Paid" else "Set aside",
                                fontSize = 12.sp, color = Mint)
                        }
                        Text(rs(x.amount), fontWeight = FontWeight.Bold)
                        if (x.bill) Checkbox(x.paid, { p ->
                            items = items.map { if (it.id == x.id) it.copy(paid = p) else it }; save()
                        })
                    }
                }
            }
            ExtendedFloatingActionButton({ adding = true }, Modifier.align(Alignment.BottomEnd).padding(20.dp),
                containerColor = if (bills) Gold else Mint, contentColor = Pine) {
                Text(if (bills) "+ Reserve money" else "+ Add expense", fontWeight = FontWeight.Bold)
            }
        }

        if (adding) Entry(if (bills) "Reserve money" else "Add expense", true,
            if (bills) listOf("Gym fee", "Extras", "Savings") else listOf("Food", "Transport", "Internet"),
            { adding = false }) { name, amount ->
            items = items + Item(System.currentTimeMillis(), name, amount, bills); save(); adding = false
        }
        if (editBudget) Entry("Money for this month", false, emptyList(), { editBudget = false }) { _, amount ->
            budget = amount; save(); editBudget = false
        }
        deleting?.let { x ->
            AlertDialog({ deleting = null },
                title = { Text("Delete ${x.name}?") },
                text = { Text("${rs(x.amount)} will go back to free money.") },
                confirmButton = { TextButton({ items = items - x; save(); deleting = null }) { Text("Delete", color = Coral) } },
                dismissButton = { TextButton({ deleting = null }) { Text("Keep") } })
        }
    }

    @Composable
    fun Entry(title: String, needsName: Boolean, chips: List<String>, close: () -> Unit, done: (String, Long) -> Unit) {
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
                            chips.forEach { c -> SuggestionChip({ name = c }, { Text(c) }) }
                        }
                    }
                }
            },
            confirmButton = {
                Button({ done(name.trim(), value) }, enabled = value > 0 && (!needsName || name.isNotBlank())) { Text("Save") }
            },
            dismissButton = { TextButton(close) { Text("Cancel") } })
    }
}
