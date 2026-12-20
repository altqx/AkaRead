package eu.kanade.tachiyomi.presentation.theme

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.util.compose.toComposeColorScheme

@Composable
fun ThemedContent(
    lightStyleRes: Int,
    darkStyleRes: Int,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val styleRes = if (darkTheme) darkStyleRes else lightStyleRes
    val context = LocalContext.current
    val uiMode = LocalConfiguration.current.uiMode
    val themedContext = remember(context, styleRes, uiMode) { ContextThemeWrapper(context, styleRes) }
    val colorScheme = remember(themedContext, uiMode) { themedContext.toComposeColorScheme() }
    MaterialExpressiveTheme(colorScheme = colorScheme) {
        CompositionLocalProvider(
            LocalContext provides themedContext,
            LocalContentColor provides colorScheme.onSurface,
        ) {
            content()
        }
    }
}

@Preview(name = "ThemedContent", showBackground = true)
@Composable
private fun ThemedContentPreview() {
    ThemedContent(
        lightStyleRes = R.style.Theme_Tachiyomi_Monet,
        darkStyleRes = R.style.Theme_Tachiyomi_Monet,
    ) {
        Surface {
            Text(
                text = "Themed preview",
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Preview(name = "ThemedContent (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun ThemedContentNightPreview() {
    ThemedContent(
        lightStyleRes = R.style.Theme_Tachiyomi_Monet,
        darkStyleRes = R.style.Theme_Tachiyomi_Monet,
    ) {
        Surface {
            Text(
                text = "Themed preview",
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
