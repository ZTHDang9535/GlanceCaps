package com.robit.id.ui

import androidx.compose.foundation.BorderStroke
import android.os.Build
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.robit.id.R
import com.robit.id.data.ModulePrefs

object UiState {
    var themeMode by mutableStateOf("system")
    var uiStyle by mutableStateOf("m3")

    fun load(p: ModulePrefs) {
        themeMode = p.themeMode
        uiStyle = p.uiStyle
    }
}

fun isGlass(): Boolean = UiState.uiStyle == "glass" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
fun isMiuix(): Boolean = UiState.uiStyle == "miuix" || UiState.uiStyle == "glass"

@Composable
fun glanceSwitchColors(): SwitchColors = if (isMiuix()) {
    val dark = appDark()
    SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = if (isGlass()) MiuixGlassDefaults.HyperBlue else Color(0xFF3482FF),
        checkedBorderColor = if (isGlass()) MiuixGlassDefaults.HyperBlue.copy(alpha = 0.7f) else Color(0xFF3482FF),
        uncheckedThumbColor = Color.White,
        uncheckedTrackColor = if (dark) Color(0xFF3A3A3C).copy(alpha = if (isGlass()) 0.7f else 1f) else Color(0xFFDCDCE0),
        uncheckedBorderColor = Color.Transparent,
    )
} else {
    SwitchDefaults.colors()
}

private class TabItem(val icon: Int, val label: String)

@Composable
fun AppTabBar(selected: Int, onSelect: (Int) -> Unit) {
    val items = listOf(
        TabItem(R.drawable.ic_grid_view, "Modules"),
        TabItem(R.drawable.ic_tune, "Settings"),
        TabItem(R.drawable.ic_person, "About"),
    )
    val backdrop = LocalMiuixBackdrop.current
    if (isGlass() && backdrop != null) {
        val view = LocalView.current
        val navItems = items.map { item ->
            top.yukonga.miuix.kmp.glass.GlassNavigationItem(
                icon = ImageVector.vectorResource(item.icon),
                label = com.robit.id.i18n.tr(item.label),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            top.yukonga.miuix.kmp.glass.GlassNavigationBar(
                items = navItems,
                selectedIndex = selected,
                onSelect = { idx ->
                    Haptics.tick(view)
                    onSelect(idx)
                },
                backdrop = backdrop,
            )
        }
    } else if (isMiuix()) {
        MiuixTabBar(items, selected, onSelect)
    } else {
        MaterialTabBar(items, selected, onSelect)
    }
}

@Composable
private fun MiuixTabBar(items: List<TabItem>, selected: Int, onSelect: (Int) -> Unit) {
    val dark = appDark()
    val view = LocalView.current
    val pillBg = if (dark) Color(0xFF1C1C1E).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.94f)
    val pillBorder = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    val activeTint = Color(0xFF3482FF)
    val activeBg = activeTint.copy(alpha = if (dark) 0.22f else 0.12f)
    val idleTint = if (dark) Color(0xFF8E8E93) else Color(0xFF6E6E73)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (dark) Color.Black else Color(0xFFF7F7F7))
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(32.dp),
                    ambientColor = Color.Black.copy(alpha = if (dark) 0.45f else 0.10f),
                    spotColor = Color.Black.copy(alpha = if (dark) 0.50f else 0.12f)
                )
                .clip(RoundedCornerShape(32.dp))
                .background(pillBg)
                .border(0.75.dp, pillBorder, RoundedCornerShape(32.dp))
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { i, item ->
                val active = selected == i
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(27.dp))
                        .background(if (active) activeBg else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            Haptics.tick(view)
                            onSelect(i)
                        }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        painterResource(item.icon),
                        contentDescription = null,
                        tint = if (active) activeTint else idleTint,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        item.label,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (active) activeTint else idleTint
                    )
                }
            }
        }
    }
}

@Composable
private fun MaterialTabBar(items: List<TabItem>, selected: Int, onSelect: (Int) -> Unit) {
    NavigationBar {
        items.forEachIndexed { i, item ->
            NavigationBarItem(
                selected = selected == i,
                onClick = { onSelect(i) },
                icon = { Icon(painterResource(item.icon), contentDescription = null) },
                label = { Text(item.label) }
            )
        }
    }
}

@Composable
fun ChoiceRow(
    title: String,
    subtitle: String?,
    options: List<Pair<String, String>>,
    selected: String,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    val label = options.firstOrNull { it.first == selected }?.second ?: ""
    val openMenu: () -> Unit = { Haptics.tick(view); open = true }
    val cs = MaterialTheme.colorScheme
    val menuOptions = options.map { MenuOption(it.first, it.second) }
    Box(Modifier.alpha(if (enabled) 1f else 0.45f)) {
        RowItem(icon = null, title = title, subtitle = subtitle, onClick = if (enabled) openMenu else null) {
            Box {
                DropdownTrigger(label, enabled, openMenu)
                OptionMenu(
                    expanded = open,
                    onDismiss = { open = false },
                    options = menuOptions,
                    selected = selected,
                    onSelect = { key ->
                        open = false
                        Haptics.tick(view)
                        onSelect(key)
                    }
                )
            }
        }
    }
}
