package com.robit.id.ui

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.robit.id.R
import com.robit.id.data.ModulePrefs

object UiState {
    var themeMode by mutableStateOf("system")
    var uiStyle by mutableStateOf("m3")

    fun load(p: ModulePrefs) {
        themeMode = p.themeMode
        // Safe migration: old "miuix" (HyperOS 3.3) falls back to "glass" (API 33+) or "m3"
        val normalized = when (p.uiStyle) {
            "m3", "glass" -> p.uiStyle
            "miuix" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) "glass" else "m3"
            else -> "m3"
        }
        if (p.uiStyle != normalized) {
            p.uiStyle = normalized
        }
        uiStyle = normalized
    }
}

fun isGlass(): Boolean = UiState.uiStyle == "glass" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
fun isMiuix(): Boolean = isGlass()

@Composable
fun glanceSwitchColors(): SwitchColors = if (isGlass()) {
    val dark = appDark()
    SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = MiuixGlassDefaults.HyperBlue,
        checkedBorderColor = MiuixGlassDefaults.HyperBlue.copy(alpha = 0.7f),
        uncheckedThumbColor = Color.White,
        uncheckedTrackColor = if (dark) Color(0xFF3A3A3C).copy(alpha = 0.7f) else Color(0xFFDCDCE0),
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
    } else {
        MaterialTabBar(items, selected, onSelect)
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
