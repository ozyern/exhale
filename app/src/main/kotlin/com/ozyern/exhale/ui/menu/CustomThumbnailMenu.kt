package com.ozyern.exhale.ui.menu

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ozyern.exhale.R
import com.ozyern.exhale.ui.component.MenuList
import com.ozyern.exhale.ui.component.MoreMenuRow
import com.ozyern.exhale.ui.component.SymbolIcon
import com.ozyern.exhale.ui.component.sf

@Composable
fun CustomThumbnailMenu(
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    MenuList {
        item {
            MoreMenuRow(
                label = stringResource(R.string.choose_from_library),
                icon = { SymbolIcon(symbol = sf("photo"), contentDescription = null) },
                onClick = {
                    onEdit()
                    onDismiss()
                },
            )
        }
        item {
            MoreMenuRow(
                label = stringResource(R.string.remove_custom_image),
                destructive = true,
                icon = { SymbolIcon(symbol = sf("trash"), contentDescription = null) },
                onClick = {
                    onRemove()
                    onDismiss()
                },
            )
        }
    }
}
