package com.spendguard.v2

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.animation.*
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

val Pine = Color(0xFF1A1E21)
val Leaf = Color(0xFF242A2D)
val Mint = Color(0xFF69AFDC)
val Gold = Color(0xFFF2B84B)
val Coral = Color(0xFFFF7B6B)
val Paper = Color(0xFFF1F6F2)
val Slate = Color(0xFF99A8C5)

data class Item(val id: Long, val name: String, val amount: Long, val bill: Boolean, val paid: Boolean = false)
