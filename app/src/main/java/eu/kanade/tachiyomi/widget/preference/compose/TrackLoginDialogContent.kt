package eu.kanade.tachiyomi.widget.preference.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R

@Composable
fun TrackLoginDialogContent(
    serviceName: String,
    @StringRes usernameLabelRes: Int?,
    initialUsername: String,
    initialPassword: String,
    isEmailKeyboard: Boolean,
    isLoggingIn: Boolean,
    onLoginClick: (username: String, password: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember(initialPassword) { mutableStateOf(initialPassword) }
    var passwordVisible by remember { mutableStateOf(false) }

    Column(modifier = modifier.padding(24.dp)) {
        Text(
            text = stringResource(R.string.log_in_to_, serviceName),
            style = MaterialTheme.typography.headlineSmall,
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text(text = stringResource(usernameLabelRes ?: R.string.username)) },
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(
                    keyboardType = if (isEmailKeyboard) KeyboardType.Email else KeyboardType.Text,
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 15.dp),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(text = stringResource(R.string.password)) },
            singleLine = true,
            visualTransformation =
                if (passwordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = null,
                    )
                }
            },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
        ) {
            Button(
                onClick = { onLoginClick(username, password) },
                enabled = !isLoggingIn,
                modifier =
                    Modifier
                        .weight(1f)
                        .height(55.dp),
            ) {
                Text(text = stringResource(if (isLoggingIn) R.string.logging_in else R.string.log_in))
            }
            if (isLoggingIn) {
                CircularProgressIndicator(
                    modifier =
                        Modifier
                            .padding(start = 12.dp)
                            .size(28.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
