/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ozyern.exhale.R
import com.ozyern.exhale.constants.HolidaySnow
import com.ozyern.exhale.constants.HolidaySnowKey
import com.ozyern.exhale.ui.component.holidaySnow
import com.ozyern.exhale.ui.ios.compat.SegmentedButton
import com.ozyern.exhale.ui.ios.compat.SingleChoiceSegmentedButtonRow
import com.ozyern.exhale.ui.ios.compat.Text
import com.ozyern.exhale.ui.ios.foundation.IosTheme
import com.ozyern.exhale.utils.rememberEnumPreference

/** How much snow falls behind the pages while Fruitcake is worn. */
@Composable
internal fun HolidaySnowChoice(modifier: Modifier = Modifier) {
    val snow = holidaySnow()
    val (_, choose) = rememberEnumPreference(HolidaySnowKey, snow)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.holiday_snow), style = IosTheme.typography.body, color = IosTheme.colors.label)
        Text(stringResource(R.string.holiday_snow_desc), style = IosTheme.typography.footnote, color = IosTheme.colors.secondaryLabel)
        Spacer(Modifier.height(10.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            HolidaySnow.entries.forEach { amount ->
                SegmentedButton(selected = snow == amount, onClick = { choose(amount) }) {
                    Text(
                        stringResource(
                            when (amount) {
                                HolidaySnow.SUBTLE -> R.string.holiday_snow_subtle
                                HolidaySnow.FESTIVE -> R.string.holiday_snow_festive
                                HolidaySnow.OFF -> R.string.holiday_snow_off
                            },
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
