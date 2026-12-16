package com.nelsul.easylife

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nelsul.easylife.core.Accounts
import com.nelsul.easylife.core.messageToShow
import com.nelsul.easylife.core.t
import com.nelsul.easylife.shared.AppTextField
import com.nelsul.easylife.shared.ErrorText
import com.nelsul.easylife.shared.LocalAppModel
import com.nelsul.easylife.shared.LogoMark
import com.nelsul.easylife.shared.PrimaryButton
import com.nelsul.easylife.shared.TextAction
import com.nelsul.easylife.shared.Theme
import com.nelsul.easylife.shared.Type
import com.nelsul.easylife.shared.Wordmark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** Sign-in at the account service: an email, then the code it sends (iOS `LoginView`). */
@Composable
fun LoginView() {
	val model = LocalAppModel.current
	val scope = rememberCoroutineScope()
	var email by rememberSaveable { mutableStateOf("") }
	var code by rememberSaveable { mutableStateOf("") }
	var codeSent by rememberSaveable { mutableStateOf(false) }
	var busy by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<String?>(null) }
	val focus = remember { FocusRequester() }

	fun run(work: suspend () -> Unit) {
		busy = true
		error = null
		scope.launch {
			try {
				work()
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				error = e.messageToShow()
			}
			busy = false
		}
	}

	fun requestCode() {
		if (busy || !email.contains("@")) return
		run {
			Accounts.requestCode(email)
			codeSent = true
		}
	}

	fun verify() {
		run {
			Accounts.verify(email, code)
			model.load()
		}
	}

	Column(
		Modifier
			.fillMaxSize()
			.safeDrawingPadding()
			.imePadding()
			.verticalScroll(rememberScrollState())
			.padding(horizontal = 24.dp)
			.padding(bottom = 32.dp),
		verticalArrangement = Arrangement.spacedBy(28.dp),
	) {
		Column(Modifier.padding(top = 48.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
			LogoMark(72.dp)
			Wordmark(Type.display(40).fontSize)
			Text(t("Groceries at home, made easy."), style = Type.text(17), color = Theme.muted)
		}

		Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
			if (codeSent) {
				Text(t("We sent a code to %@. Type it here.", email), style = Type.text(15), color = Theme.muted)
				AppTextField(
					value = code,
					onValueChange = { v -> code = v.filter { it.isDigit() }.take(6) },
					placeholder = t("6-digit code"),
					modifier = Modifier.focusRequester(focus).semantics { contentType = ContentType.SmsOtpCode },
					keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
					keyboardActions = KeyboardActions(onDone = { if (!busy && code.length >= 6) verify() }),
				)
				PrimaryButton(t("Sign in"), ::verify, enabled = !busy && code.length >= 6, busy = busy)
				TextAction(t("Use another email"), {
					codeSent = false
					code = ""
					error = null
				}, Modifier.fillMaxWidth(), bold = true)
				// The field gets the focus once it's on screen.
				LaunchedEffect(Unit) {
					delay(100)
					focus.requestFocus()
				}
			} else {
				AppTextField(
					value = email,
					onValueChange = { email = it },
					placeholder = t("Your email"),
					modifier = Modifier.semantics { contentType = ContentType.EmailAddress },
					keyboardOptions = KeyboardOptions(
						capitalization = KeyboardCapitalization.None,
						autoCorrectEnabled = false,
						keyboardType = KeyboardType.Email,
						imeAction = ImeAction.Send,
					),
					keyboardActions = KeyboardActions(onSend = { requestCode() }),
				)
				PrimaryButton(t("Send code"), ::requestCode, enabled = !busy && email.contains("@"), busy = busy)
			}
			error?.let { ErrorText(it) }
		}
	}
}
