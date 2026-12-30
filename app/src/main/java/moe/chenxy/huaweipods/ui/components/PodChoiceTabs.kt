package moe.chenxy.huaweipods.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PodChoiceTabs(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    TabRowWithContour(
        tabs = tabs,
        selectedTabIndex = selectedTabIndex,
        onTabSelected = onTabSelected,
        modifier = modifier,
        height = with(LocalDensity.current) { maxOf(50.dp, 24.sp.toDp() + 18.dp) },
        colors = TabRowDefaults.tabRowColors(
            backgroundColor = colors.onSurface.copy(alpha = 0.07f),
            selectedContentColor = colors.primary,
        ),
    )
}
