package com.pocketpilot.app.ui

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.TabletAndroid
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.ui.graphics.vector.ImageVector
import com.pocketpilot.app.R

enum class PocketPilotDestination(
    val route: String,
    @StringRes val labelRes: Int,
    @StringRes val contentDescriptionRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    TABLET(
        route = "tablet",
        labelRes = R.string.tab_tablet,
        contentDescriptionRes = R.string.tab_tablet_cd,
        selectedIcon = Icons.Rounded.TabletAndroid,
        unselectedIcon = Icons.Outlined.TabletAndroid,
    ),
    TV(
        route = "tv",
        labelRes = R.string.tab_tv,
        contentDescriptionRes = R.string.tab_tv_cd,
        selectedIcon = Icons.Rounded.Tv,
        unselectedIcon = Icons.Outlined.Tv,
    ),
    CAST(
        route = "cast",
        labelRes = R.string.tab_cast,
        contentDescriptionRes = R.string.tab_cast_cd,
        selectedIcon = Icons.Rounded.Cast,
        unselectedIcon = Icons.Outlined.Cast,
    ),
}
