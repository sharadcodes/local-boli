package `in`.sharadraj.localboli.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.sharadraj.localboli.App
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.app
import `in`.sharadraj.localboli.data.Appearance
import `in`.sharadraj.localboli.engine.languageName
import `in`.sharadraj.localboli.data.Settings

// The colours of the icon: ink, marigold and paper. Cards are lighter than the page in both modes.
private val Ink = Color(0xFF14171C)
private val Marigold = Color(0xFFFFB020)
private val Cream = Color(0xFFFFE6B3)

private val light = lightColorScheme(
    primary = Ink, onPrimary = Color(0xFFFFC04D), primaryContainer = Marigold, onPrimaryContainer = Ink,
    secondary = Color(0xFF855700), onSecondary = Color.White, secondaryContainer = Cream, onSecondaryContainer = Ink,
    tertiary = Color(0xFF855700), onTertiary = Color.White, tertiaryContainer = Cream, onTertiaryContainer = Ink,
    background = Color(0xFFFAF6EE), onBackground = Ink, surface = Color(0xFFFAF6EE), onSurface = Ink,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFDF8), surfaceContainerHighest = Color(0xFFEDE7DB),
    surfaceVariant = Color(0xFFEDE7DB), onSurfaceVariant = Color(0xFF625C52), outline = Color(0xFF857D70), outlineVariant = Color(0xFFE3DCCE),
    surfaceTint = Marigold, error = Color(0xFFB3261E),
)
private val dark = darkColorScheme(
    primary = Marigold, onPrimary = Ink, primaryContainer = Marigold, onPrimaryContainer = Ink,
    secondary = Color(0xFFFFCB6B), onSecondary = Ink, secondaryContainer = Color(0xFF4A3508), onSecondaryContainer = Cream,
    tertiary = Color(0xFFFFCB6B), onTertiary = Ink, tertiaryContainer = Color(0xFF4A3508), onTertiaryContainer = Cream,
    background = Color(0xFF0F1115), onBackground = Color(0xFFF1EEE8), surface = Color(0xFF0F1115), onSurface = Color(0xFFF1EEE8),
    surfaceContainerLowest = Color(0xFF0B0D10), surfaceContainerLow = Color(0xFF1A1D23), surfaceContainer = Color(0xFF1A1D23),
    surfaceContainerHigh = Color(0xFF22262D), surfaceContainerHighest = Color(0xFF2D323A),
    surfaceVariant = Color(0xFF2D323A), onSurfaceVariant = Color(0xFFABAEB4), outline = Color(0xFF7F8691), outlineVariant = Color(0xFF2D323A),
    surfaceTint = Marigold, error = Color(0xFFFFB4AB),
)

/** Whether the app is dark now: what the user chose, or else what the phone is set to. */
@Composable
fun isDark(): Boolean = when (rememberApp().second.appearance) {
    Appearance.System -> isSystemInDarkTheme()
    Appearance.Light -> false
    Appearance.Dark -> true
}

/** The app's mark. Its sound bars are marigold, deeper on light paper so that they stay visible. */
@Composable
fun Logo(modifier: Modifier = Modifier) {
    Box(modifier) {
        Icon(painterResource(R.drawable.ic_logo_letter), null, Modifier.matchParentSize(), tint = MaterialTheme.colorScheme.onSurface)
        Icon(painterResource(R.drawable.ic_logo_sound), null, Modifier.matchParentSize(), tint = if (isDark()) Marigold else Color(0xFFE69500))
    }
}

@OptIn(ExperimentalTextApi::class)
private fun family(font: Int, vararg weights: Int) =
    FontFamily(weights.map { Font(font, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })

private val Sans = family(R.font.google_sans, 400, 500, 600)
/** For addresses, model names and other things that are typed exactly. */
val MonoFamily = family(R.font.jetbrains_mono, 400)
val Mono = TextStyle(fontFamily = MonoFamily, fontSize = 14.sp)

private fun Typography.inSans(): Typography {
    fun TextStyle.sans() = copy(fontFamily = Sans, letterSpacing = 0.sp)
    return Typography(
        displayLarge.sans(), displayMedium.sans(), displaySmall.sans(), headlineLarge.sans(), headlineMedium.sans(), headlineSmall.sans(),
        titleLarge.sans(), titleMedium.sans(), titleSmall.sans(), bodyLarge.sans(), bodyMedium.sans(), bodySmall.sans(), labelLarge.sans(), labelMedium.sans(), labelSmall.sans(),
    )
}

@Composable
fun BoliTheme(content: @Composable () -> Unit) {
    val t = remember { Typography().inSans() }
    MaterialTheme(
        colorScheme = if (isDark()) dark else light,
        typography = t.copy(
            headlineMedium = t.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
            titleMedium = t.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        ),
        content = content,
    )
}

/** A text in the app's language. */
@Composable
fun tr(@StringRes id: Int, vararg args: Any): String = stringResource(id, *args)

/** The name of a spoken language, in the app's language. */
@Composable
fun localName(code: String): String = languageName(code, LocalConfiguration.current.locales[0])

/** The app's objects and the current settings. */
@Composable
fun rememberApp(): Pair<App, Settings> {
    val app = LocalContext.current.app
    val s by app.settings.flow.collectAsState()
    return app to s
}

@Composable
fun Page(title: String, onBack: (() -> Unit)?, content: LazyListScope.() -> Unit) {
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding(), start = insets.calculateLeftPadding(direction), end = insets.calculateRightPadding(direction))) {
        Row(Modifier.fillMaxWidth().padding(start = if (onBack == null) 20.dp else 4.dp, end = 20.dp, top = 8.dp, bottom = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), tr(R.string.back)) }
            if (onBack == null) Logo(Modifier.padding(end = 10.dp).size(38.dp))
            Text(title, Modifier.padding(start = if (onBack == null) 0.dp else 4.dp).semantics { heading() }, style = if (onBack == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = insets.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun Card(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = color) { Column(Modifier.padding(vertical = 6.dp), content = content) }
}

@Composable
fun Section(text: String) {
    Text(text, Modifier.padding(start = 4.dp, top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RowScaffold(modifier: Modifier, title: String, detail: String?, end: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!detail.isNullOrEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        end()
    }
}

@Composable
fun LinkRow(title: String, detail: String? = null, onClick: () -> Unit) =
    RowScaffold(Modifier.clickable(role = Role.Button, onClick = onClick), title, detail) {
        Icon(painterResource(R.drawable.ic_next), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }

@Composable
fun ToggleRow(title: String, detail: String? = null, on: Boolean, onChange: (Boolean) -> Unit) =
    RowScaffold(Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange), title, detail) { Switch(on, null) }

@Composable
fun ActionRow(title: String, detail: String? = null, onClick: (() -> Unit)? = null, end: @Composable () -> Unit) =
    RowScaffold(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick), title, detail, end)

@Composable
fun SmallIcon(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick) { Icon(painterResource(icon), label, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}
