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
    modifier: Modifier = Modifier
) {
    var normalText by remember { mutableStateOf("") }
    var passwordText by remember { mutableStateOf("") }
    var emailText by remember { mutableStateOf("") }
    var urlText by remember { mutableStateOf("") }
    var phoneText by remember { mutableStateOf("") }
    var numberText by remember { mutableStateOf("") }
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

            // 6. Number Field
            OutlinedTextField(
                value = numberText,
                onValueChange = { numberText = it },
                label = { Text("6. Number Field") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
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
