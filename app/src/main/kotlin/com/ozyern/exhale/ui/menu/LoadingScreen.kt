/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.ui.menu

import com.ozyern.exhale.ui.component.GlassDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import com.ozyern.exhale.ui.component.ShimmerLine
import com.ozyern.exhale.ui.ios.compat.AppTheme
import com.ozyern.exhale.ui.ios.compat.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ozyern.exhale.R

/** Progress dialog with a shimmer indicator and percentage. */
@Composable
fun LoadingScreen(
    isVisible: Boolean,
    value: Int,
) {
    if (isVisible) {
        GlassDialog(onDismissRequest = {}, width = 248.dp) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .width(200.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                ShimmerLine(fraction = 0.6f, height = 8.dp)

                Text(
                    text = stringResource(R.string.progress_percent, value.toString()),
                    color = AppTheme.colorScheme.onSurface,
                    fontSize = 26.sp,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
}
