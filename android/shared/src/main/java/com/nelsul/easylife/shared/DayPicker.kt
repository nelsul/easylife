package com.nelsul.easylife.shared

import android.content.res.Configuration
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.AppLanguage
import com.nelsul.easylife.core.Formats
import com.nelsul.easylife.core.t
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Picking a day (iOS `DatePicker(displayedComponents: .date)`): a calendar in a dialog, in the app's
 * language (which can differ from the phone's), with the chosen day on top. [onPicked] gets the day
 * when the person taps Done; the dialog closes either way through [onDismiss].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPickerDialog(day: LocalDate, onPicked: (LocalDate) -> Unit, onDismiss: () -> Unit) {
	val state = rememberDatePickerState(initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
	val colors = DatePickerDefaults.colors(containerColor = Theme.card)
	DatePickerDialog(
		onDismissRequest = onDismiss,
		confirmButton = {
			TextButton(onClick = {
				state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
				onDismiss()
			}) { Text(t("Done"), style = Type.text(16, FontWeight.SemiBold), color = Theme.accent) }
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text(t("Cancel"), style = Type.text(16, FontWeight.Medium), color = Theme.accent) }
		},
		colors = colors,
	) {
		val base = LocalConfiguration.current
		val locale = AppLanguage.locale
		val configuration = remember(base, locale) { Configuration(base).apply { setLocale(locale) } }
		CompositionLocalProvider(LocalConfiguration provides configuration) {
			DatePicker(
				state,
				title = null,
				headline = {
					val picked = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
					Text(
						picked?.let { Formats.abbreviatedDate(it) } ?: "",
						style = Type.display(26),
						color = Theme.text,
						modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 20.dp, bottom = 12.dp),
					)
				},
				showModeToggle = false,
				colors = colors,
			)
		}
	}
}
