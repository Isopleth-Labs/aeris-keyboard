package com.aeris.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TestInputHarnessScreen(
    onBackClick: () -> Unit,
    onNavigate: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var normalText by remember { mutableStateOf("") }
    var passwordText by remember { mutableStateOf("") }
    var emailText by remember { mutableStateOf("") }
    var urlText by remember { mutableStateOf("") }
    var phoneText by remember { mutableStateOf("") }
    var numberText by remember { mutableStateOf("") }
    var decimalNumberText by remember { mutableStateOf("") }
    var numericPasswordText by remember { mutableStateOf("") }
    var multilineText by remember { mutableStateOf("") }
    var searchText by remember { mutableStateOf("") }
    var sendText by remember { mutableStateOf("") }
    var doneText by remember { mutableStateOf("") }
    var nextText by remember { mutableStateOf("") }
    var goText by remember { mutableStateOf("") }

    val colors = MaterialTheme.colorScheme
    val tfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface
    )
    val shape = RoundedCornerShape(12.dp)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Input Field Verification",
                        fontSize = 19.sp,
                        color = colors.onBackground
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Human Target-Tap Benchmark Control
            val context = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.material3.Card(
                shape = shape,
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Real Production Keyboard Calibration",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.primary
                    )
                    Text(
                        text = "Focus '1. Normal Text' below to open the real IME, then start the 250-target human tap test directly on the real dark keyboard surface.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        androidx.compose.material3.Button(
                            onClick = {
                                val intent = android.content.Intent("com.aeris.keyboard.action.START_HUMAN_BENCHMARK")
                                context.sendBroadcast(intent)
                            }
                        ) {
                            Text("Start Real IME Test")
                        }
                        androidx.compose.material3.OutlinedButton(
                            onClick = {
                                val intent = android.content.Intent("com.aeris.keyboard.action.STOP_HUMAN_BENCHMARK")
                                context.sendBroadcast(intent)
                            }
                        ) {
                            Text("Stop & Save")
                        }
                    }
                    if (onNavigate != null) {
                        androidx.compose.material3.Button(
                            onClick = { onNavigate("settings/competitive-benchmark") },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open Competitive Typing Benchmark")
                        }
                    }
                }
            }

            // F2.15R4 Physical Candidate Selection Card
            val currentConfig by com.aeris.core.model.config.RuntimeKeyboardConfigStore.config.collectAsState()
            androidx.compose.material3.Card(
                shape = shape,
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "F2.15R5 Candidate Selection (Blind Testing)",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.primary
                    )
                    Text(
                        text = "Active: ${when (currentConfig.coreVisualMode) {
                            com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V2 -> "Candidate 2"
                            com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V3 -> "Candidate 3"
                            else -> "Candidate 0"
                        }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    val context = androidx.compose.ui.platform.LocalContext.current
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        androidx.compose.material3.Button(
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                            onClick = {
                                com.aeris.core.model.config.RuntimeKeyboardConfigStore.setCoreVisualMode(com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF)
                                context.sendBroadcast(android.content.Intent("com.aeris.keyboard.action.SET_CORE_VISUAL_MODE").apply {
                                    setPackage(context.packageName)
                                    putExtra("mode", "VISUAL_OFF")
                                })
                            },
                            colors = if (currentConfig.coreVisualMode == com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF)
                                androidx.compose.material3.ButtonDefaults.buttonColors()
                            else
                                androidx.compose.material3.ButtonDefaults.outlinedButtonColors()
                        ) {
                            Text("Candidate 0", maxLines = 1)
                        }
                        androidx.compose.material3.Button(
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                            onClick = {
                                com.aeris.core.model.config.RuntimeKeyboardConfigStore.setCoreVisualMode(com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V2)
                                context.sendBroadcast(android.content.Intent("com.aeris.keyboard.action.SET_CORE_VISUAL_MODE").apply {
                                    setPackage(context.packageName)
                                    putExtra("mode", "CONTACT_ACK_V2")
                                })
                            },
                            colors = if (currentConfig.coreVisualMode == com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V2)
                                androidx.compose.material3.ButtonDefaults.buttonColors()
                            else
                                androidx.compose.material3.ButtonDefaults.outlinedButtonColors()
                        ) {
                            Text("Candidate 2", maxLines = 1)
                        }
                        androidx.compose.material3.Button(
                            modifier = Modifier.weight(1f),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                            onClick = {
                                com.aeris.core.model.config.RuntimeKeyboardConfigStore.setCoreVisualMode(com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V3)
                                context.sendBroadcast(android.content.Intent("com.aeris.keyboard.action.SET_CORE_VISUAL_MODE").apply {
                                    setPackage(context.packageName)
                                    putExtra("mode", "CONTACT_ACK_V3")
                                })
                            },
                            colors = if (currentConfig.coreVisualMode == com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V3)
                                androidx.compose.material3.ButtonDefaults.buttonColors()
                            else
                                androidx.compose.material3.ButtonDefaults.outlinedButtonColors()
                        ) {
                            Text("Candidate 3", maxLines = 1)
                        }
                    }
                }
            }

            // 1. Normal Text
            OutlinedTextField(
                value = normalText,
                onValueChange = { normalText = it },
                label = { Text("1. Normal Text") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Default),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 2. Password Field
            OutlinedTextField(
                value = passwordText,
                onValueChange = { passwordText = it },
                label = { Text("2. Password (Secure)") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 3. Email Field
            OutlinedTextField(
                value = emailText,
                onValueChange = { emailText = it },
                label = { Text("3. Email Address (@ key)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 4. URL Field
            OutlinedTextField(
                value = urlText,
                onValueChange = { urlText = it },
                label = { Text("4. URL (/ key)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 5. Phone Field
            OutlinedTextField(
                value = phoneText,
                onValueChange = { phoneText = it },
                label = { Text("5. Phone Number") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 6. Number Field (Integer)
            OutlinedTextField(
                value = numberText,
                onValueChange = { numberText = it },
                label = { Text("6. Integer Number Field") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 6b. Decimal Number Field
            OutlinedTextField(
                value = decimalNumberText,
                onValueChange = { decimalNumberText = it },
                label = { Text("6b. Decimal Number Field") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 6c. Signed Number Field
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    android.widget.EditText(ctx).apply {
                        hint = "6c. Signed Number Field (-)"
                        inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                        setHintTextColor(android.graphics.Color.GRAY)
                        setTextColor(android.graphics.Color.WHITE)
                        setBackgroundResource(android.R.drawable.edit_text)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            )

            // 6d. Signed Decimal Number Field
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { ctx ->
                    android.widget.EditText(ctx).apply {
                        hint = "6d. Signed Decimal Field (- and .)"
                        inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                        setHintTextColor(android.graphics.Color.GRAY)
                        setTextColor(android.graphics.Color.WHITE)
                        setBackgroundResource(android.R.drawable.edit_text)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            )

            // 6e. Numeric Password Field
            OutlinedTextField(
                value = numericPasswordText,
                onValueChange = { numericPasswordText = it },
                label = { Text("6e. Numeric Password (PIN)") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 7. Multiline Field
            OutlinedTextField(
                value = multilineText,
                onValueChange = { multilineText = it },
                label = { Text("7. Multiline Text (Return ↵)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Default),
                shape = shape,
                colors = tfColors,
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            // 8. Search Action
            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                label = { Text("8. Search Action (Magnifying Glass 🔍)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 9. Send Action
            OutlinedTextField(
                value = sendText,
                onValueChange = { sendText = it },
                label = { Text("9. Send Action (Paper Plane 📤)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Send),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 10. Done Action
            OutlinedTextField(
                value = doneText,
                onValueChange = { doneText = it },
                label = { Text("10. Done Action (Checkmark ✓)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 11. Next Action
            OutlinedTextField(
                value = nextText,
                onValueChange = { nextText = it },
                label = { Text("11. Next Action (Next Arrow ➔)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            // 12. Go Action
            OutlinedTextField(
                value = goText,
                onValueChange = { goText = it },
                label = { Text("12. Go Action (Right Arrow ➔)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Go),
                shape = shape,
                colors = tfColors,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(60.dp))
        }
    }
}
