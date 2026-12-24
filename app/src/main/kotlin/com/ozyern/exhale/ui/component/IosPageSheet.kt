/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.component

import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme

/**
 * The full-screen the design system page sheet the New Playlist sheet uses: edge to edge, just under the
 * status bar, a close button and a centred title, rising on a critically damped spring.
 */
@Composable
fun IosPageSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = IosTheme.colors
    PageSheet(
        onDismissRequest = onDismiss,
        header = { close ->
            SheetButton(close, Modifier.align(Alignment.CenterStart)) {
                SymbolIcon(symbol = sf("SFXmark"), contentDescription = stringResource(R.string.close), size = 18.dp, tint = colors.label)
            }
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.label,
                modifier = Modifier.align(Alignment.Center),
            )
        },
    ) {
        Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp), content = content)
    }
}
