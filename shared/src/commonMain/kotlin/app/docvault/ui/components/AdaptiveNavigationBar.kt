package app.docvault.ui.components

import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import app.docvault.platform.PlatformKind
import app.docvault.platform.currentPlatform
import app.docvault.ui.theme.DocVaultTheme

data class NavItem(val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

/**
 * Bottom navigation, fixed four destinations (HO-3 BottomNav). Selected = brand colour + 600 weight;
 * iOS shows a filled icon and no indicator, Android shows the Material active-indicator pill (HO-2).
 */
@Composable
fun AdaptiveNavigationBar(items: List<NavItem>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val c = DocVaultTheme.colors
    val ios = currentPlatform == PlatformKind.Ios
    NavigationBar(containerColor = c.bgSurface) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            NavigationBarItem(
                selected = selected,
                onClick = { onSelect(index) },
                icon = {
                    Icon(
                        imageVector = if (selected && ios) item.selectedIcon else item.icon,
                        contentDescription = null, // the label names the tab
                    )
                },
                label = {
                    // One line at any font size: four labels share the width, so they stop growing at 1.5×.
                    FontScaleCap(1.5f) {
                        Text(
                            item.label,
                            style = DocVaultTheme.type.tab,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = c.brandPrimary,
                    selectedTextColor = c.brandPrimary,
                    unselectedIconColor = c.textSecondary,
                    unselectedTextColor = c.textSecondary,
                    indicatorColor = if (ios) Color.Transparent else c.brandTint,
                ),
            )
        }
    }
}

/**
 * Navigation rail for tablets, unfolded foldables and landscape (Material 3 adaptive navigation): the
 * same destinations as the bottom bar, down the leading edge, so content keeps the full height.
 */
@Composable
fun AdaptiveNavigationRail(items: List<NavItem>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    val c = DocVaultTheme.colors
    val ios = currentPlatform == PlatformKind.Ios
    NavigationRail(containerColor = c.bgSurface, modifier = modifier) {
        androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.weight(1f))
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            NavigationRailItem(
                selected = selected,
                onClick = { onSelect(index) },
                icon = { Icon(if (selected && ios) item.selectedIcon else item.icon, contentDescription = null) },
                label = {
                    FontScaleCap(1.5f) {
                        Text(item.label, style = DocVaultTheme.type.tab, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false)
                    }
                },
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = c.brandPrimary,
                    selectedTextColor = c.brandPrimary,
                    unselectedIconColor = c.textSecondary,
                    unselectedTextColor = c.textSecondary,
                    indicatorColor = if (ios) Color.Transparent else c.brandTint,
                ),
            )
        }
        // Destinations sit in the middle of the rail, within reach of either hand on a tablet.
        androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.weight(1f))
    }
}
