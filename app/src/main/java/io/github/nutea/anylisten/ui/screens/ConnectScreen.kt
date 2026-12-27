package io.github.nutea.anylisten.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.ui.ConnectUiState
import io.github.nutea.anylisten.ui.crossfadeSpec
import io.github.nutea.anylisten.ui.pressFeedback
import io.github.nutea.anylisten.ui.rememberMotionEnabled

@Composable
fun ConnectScreen(
    state: ConnectUiState,
    onUrl: (String) -> Unit,
    onPassword: (String) -> Unit,
    onTest: () -> Unit,
    onLogin: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val canTest = !state.busy && state.url.isNotBlank()
    val canLogin = canTest && state.password.isNotBlank()
    var testing by rememberSaveable { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var showTestResult by rememberSaveable { mutableStateOf(state.helloOk != null) }
    val loginPress = remember { MutableInteractionSource() }
    val motion = rememberMotionEnabled()
    val pane = stringResource(R.string.connect_title)
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { showPassword = false }

    fun submit(test: Boolean) {
        if (!canTest || (!test && !canLogin)) return
        keyboard?.hide()
        focus.clearFocus()
        showPassword = false
        testing = test
        showTestResult = test
        if (test) onTest() else onLogin()
    }

    Surface(Modifier.fillMaxSize().semantics { paneTitle = pane }) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to colors.primary.copy(alpha = .08f), .45f to colors.primary.copy(alpha = 0f),
            )).safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 472.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painterResource(R.drawable.any_listen_official), null,
                    Modifier.size(76.dp).shadow(8.dp, RoundedCornerShape(19.dp)),
                )
                Text(
                    stringResource(R.string.app_name), Modifier.padding(top = 16.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.connect_intro), Modifier.padding(top = 8.dp, start = 10.dp, end = 10.dp),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(32.dp))
                Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainer) {
                    val fieldColors = TextFieldDefaults.colors(
                        focusedContainerColor = colors.primary.copy(alpha = .055f),
                        unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent, focusedLeadingIconColor = colors.primary,
                    )
                    Column {
                        TextField(
                            value = state.url, enabled = !state.busy,
                            onValueChange = {
                                if (it != state.url) showTestResult = false
                                onUrl(it)
                            },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Server URL" },
                            colors = fieldColors, singleLine = true,
                            label = { Text(stringResource(R.string.connect_url)) },
                            placeholder = { Text("https://music.example.com") },
                            leadingIcon = { Icon(Icons.Outlined.Link, null, Modifier.size(22.dp)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        )
                        HorizontalDivider(Modifier.padding(start = 48.dp), thickness = .5.dp, color = colors.outlineVariant)
                        TextField(
                            value = state.password, onValueChange = onPassword, enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Password" },
                            colors = fieldColors, singleLine = true,
                            label = { Text(stringResource(R.string.connect_password)) },
                            leadingIcon = { Icon(Icons.Outlined.Lock, null, Modifier.size(21.dp)) },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }, enabled = !state.busy) {
                                    Icon(
                                        if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        stringResource(if (showPassword) R.string.hide_password else R.string.show_password),
                                        Modifier.size(21.dp),
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit(false) }),
                        )
                    }
                }
                // A connection test only applies to the server that was tested.
                val hello = state.helloOk.takeIf { showTestResult && !state.busy }
                val feedback = state.error?.let { it to true } ?: hello?.let {
                    stringResource(if (it) R.string.hello_ok else R.string.hello_failed) to !it
                }
                AnimatedContent(
                    feedback, transitionSpec = { crossfadeSpec(motion) }, label = "connection status",
                ) { result ->
                    if (result != null) {
                        Box(Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                            Notice(result.first, error = result.second)
                        }
                    }
                }
                val busyText = stringResource(if (testing) R.string.utility_testing else R.string.utility_connecting)
                Button(
                    onClick = { submit(false) }, enabled = canLogin, shape = RoundedCornerShape(16.dp),
                    interactionSource = loginPress,
                    colors = ButtonDefaults.buttonColors(
                        disabledContainerColor = colors.primary.copy(alpha = .1f),
                        disabledContentColor = colors.onSurfaceVariant.copy(alpha = .8f),
                    ),
                    modifier = Modifier.padding(top = 20.dp).fillMaxWidth().heightIn(min = 54.dp)
                        .pressFeedback(loginPress, .98f).semantics { if (state.busy && !testing) stateDescription = busyText },
                ) {
                    if (state.busy && !testing) ConnectionSpinner()
                    Text(stringResource(R.string.connect_action), style = MaterialTheme.typography.titleMedium)
                }
                TextButton(
                    onClick = { submit(true) }, enabled = canTest,
                    modifier = Modifier.padding(top = 4.dp).fillMaxWidth().heightIn(min = 48.dp)
                        .semantics { if (state.busy && testing) stateDescription = busyText },
                ) {
                    if (state.busy && testing) ConnectionSpinner()
                    Text(stringResource(R.string.connect_test))
                }
                Row(
                    Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.VerifiedUser, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                    Text(
                        stringResource(R.string.connect_security), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionSpinner() {
    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    Spacer(Modifier.width(8.dp))
}
