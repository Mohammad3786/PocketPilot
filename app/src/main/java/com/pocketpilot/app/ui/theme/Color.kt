package com.pocketpilot.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Brand accent (electric violet). #8B5CF6 is reserved for icons/graphic marks;
// text/foreground pairs use contrast-verified shades >= 4.5:1 against their background.
val ElectricVioletBrand = Color(0xFF8B5CF6)

// Dark theme palette (default near-black)
val DarkBackground = Color(0xFF0A0A0E)
val DarkSurface = Color(0xFF14141B)
val DarkSurfaceVariant = Color(0xFF1D1D27)
val DarkSurfaceContainerLow = Color(0xFF111118)
val DarkSurfaceContainer = Color(0xFF16161F)
val DarkSurfaceContainerHigh = Color(0xFF1D1D27)
val DarkSurfaceContainerHighest = Color(0xFF262634)
val DarkOnBackground = Color(0xFFF4F3F8) // 17.90:1 on #0A0A0E
val DarkOnSurface = Color(0xFFF4F3F8) // 16.60:1 on #14141B
val DarkOnSurfaceVariant = Color(0xFFC4C1D4) // 9.49:1 on #1D1D27
val DarkPrimary = Color(0xFFA78BFA) // 6.74:1 on #14141B, 7.26:1 on #0A0A0E
val DarkOnPrimary = Color(0xFF110029) // 7.31:1 on #A78BFA
val DarkPrimaryContainer = Color(0xFF2E1A5C)
val DarkOnPrimaryContainer = Color(0xFFEDE9FE) // 12.47:1 on #2E1A5C
val DarkSecondary = Color(0xFFC4B5FD)
val DarkOnSecondary = Color(0xFF1B1138)
val DarkSecondaryContainer = Color(0xFF27223B)
val DarkOnSecondaryContainer = Color(0xFFE4DFFF) // 11.83:1 on #27223B
val DarkOutline = Color(0xFF9E9BB2) // 6.80:1 on #14141B
val DarkOutlineVariant = Color(0xFF2E2D3D)
val DarkError = Color(0xFFFCA5A5) // 9.03:1 on #3B0712
val DarkOnError = Color(0xFF3B0712)
val DarkErrorContainer = Color(0xFF3D151B)
val DarkOnErrorContainer = Color(0xFFFCA5A5) // 8.37:1 on #3D151B

// Light theme palette
val LightBackground = Color(0xFFF8F7FC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFECE9F5)
val LightSurfaceContainerLow = Color(0xFFF4F2FA)
val LightSurfaceContainer = Color(0xFFEFECF7)
val LightSurfaceContainerHigh = Color(0xFFEAE6F4)
val LightSurfaceContainerHighest = Color(0xFFE2DDF0)
val LightOnBackground = Color(0xFF16141F) // 17.07:1 on #F8F7FC
val LightOnSurface = Color(0xFF16141F) // 18.20:1 on #FFFFFF
val LightOnSurfaceVariant = Color(0xFF49455A) // 7.69:1 on #ECE9F5
val LightPrimary = Color(0xFF6D28D9) // 6.67:1 on #F8F7FC, 5.93:1 on #ECE9F5
val LightOnPrimary = Color(0xFFFFFFFF) // 7.10:1 on #6D28D9
val LightPrimaryContainer = Color(0xFFEDE9FE)
val LightOnPrimaryContainer = Color(0xFF2E1065) // 12.83:1 on #EDE9FE
val LightSecondary = Color(0xFF5B21B6)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFE8E3F7)
val LightOnSecondaryContainer = Color(0xFF241645)
val LightOutline = Color(0xFF5D5870) // 6.78:1 on #FFFFFF, 5.67:1 on #ECE9F5
val LightOutlineVariant = Color(0xFFD5CFE5)
val LightError = Color(0xFFB91C1C) // 6.47:1 with #FFFFFF
val LightOnError = Color(0xFFFFFFFF)
val LightErrorContainer = Color(0xFFFEE2E2)
val LightOnErrorContainer = Color(0xFF991B1B) // 6.80:1 on #FEE2E2

@Immutable
data class SemanticColors(
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val neutralContainer: Color,
    val onNeutralContainer: Color,
)

val DarkSemanticColors = SemanticColors(
    successContainer = Color(0xFF123126),
    onSuccessContainer = Color(0xFF6EE7B7), // 9.23:1
    warningContainer = Color(0xFF3B280D),
    onWarningContainer = Color(0xFFFCD34D), // 9.74:1
    infoContainer = Color(0xFF1A2442),
    onInfoContainer = Color(0xFF93C5FD), // 8.47:1
    errorContainer = Color(0xFF3D151B),
    onErrorContainer = Color(0xFFFCA5A5), // 8.37:1
    neutralContainer = Color(0xFF23232F),
    onNeutralContainer = Color(0xFFD4D2E0), // 10.42:1
)

val LightSemanticColors = SemanticColors(
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF166534), // 6.49:1
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF92400E), // 6.37:1
    infoContainer = Color(0xFFDBEAFE),
    onInfoContainer = Color(0xFF1E40AF), // 7.15:1
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B), // 6.80:1
    neutralContainer = Color(0xFFECE9F5),
    onNeutralContainer = Color(0xFF49455A), // 7.69:1
)
