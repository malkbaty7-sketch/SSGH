package com.forgeprom.studio.ui.screens

import com.forgeprom.studio.ui.components.PrimaryActionButton

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.security.LocalAuthStore
import com.forgeprom.studio.ui.i18n.Text as LocalizedText
import com.forgeprom.studio.ui.navigation.AppNavHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AuthRoot(container: AppContainer) {
    // قفل PIN اختياري حقيقي: إن فعّله المستخدم لا تُفتح الشاشات ولا
    // المحادثات قبل إدخاله في كل إقلاع. تسجيل الدخول الحسابي يبقى اختياريًا.
    var lockState by remember { mutableStateOf<Boolean?>(null) }
    var unlocked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        lockState = withContext(Dispatchers.IO) {
            runCatching { container.appLock.isEnabled() }.getOrDefault(false)
        }
    }
    if (lockState == null) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        return
    }
    if (lockState == true && !unlocked) {
        AppLockScreen(container = container, onUnlocked = { unlocked = true })
        return
    }
    // تسجيل الدخول اختياري بالكامل: يدخل المستخدم للتطبيق مباشرة،
    // وإذا سجّل دخوله تُحفظ جلسته محلياً فلا يُطلب منه الدخول مجدداً.
    var showOptionalAuth by remember { mutableStateOf(false) }
    var accountExists by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(showOptionalAuth) {
        if (showOptionalAuth) {
            accountExists = withContext(Dispatchers.IO) {
                runCatching { container.auth.hasAccount() }.getOrDefault(false)
            }
        }
    }

    if (showOptionalAuth) {
        AuthScreen(
            authStore = container.auth,
            hasAccount = accountExists == true,
            onAuthenticated = { showOptionalAuth = false },
            onSkip = { showOptionalAuth = false }
        )
    } else {
        AppNavHost(
            container = container,
            onSignOut = {
                container.auth.signOut()
                showOptionalAuth = true
            }
        )
    }
}

private enum class AuthMode { SIGN_IN, SIGN_UP }

@Composable
fun AuthScreen(
    authStore: LocalAuthStore,
    hasAccount: Boolean,
    onAuthenticated: () -> Unit,
    onSkip: (() -> Unit)? = null
) {
    var mode by remember(hasAccount) { mutableStateOf(if (hasAccount) AuthMode.SIGN_IN else AuthMode.SIGN_UP) }
    var email by remember(hasAccount) { mutableStateOf(runCatching { authStore.savedEmail().orEmpty() }.getOrDefault("")) }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var emailError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var confirmationError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun submit() {
        emailError = null
        passwordError = null
        confirmationError = null
        error = null
        success = null
        val normalizedEmail = email.trim()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(normalizedEmail).matches()) {
            emailError = "أدخل بريداً إلكترونياً صحيحاً."
        }
        if (password.isEmpty()) {
            passwordError = "أدخل كلمة المرور."
        } else if (mode == AuthMode.SIGN_UP && password.length < 8) {
            passwordError = "استخدم ٨ أحرف على الأقل."
        }
        if (mode == AuthMode.SIGN_UP && confirmation != password) {
            confirmationError = "كلمتا المرور غير متطابقتين."
        }
        if (emailError != null || passwordError != null || confirmationError != null) return

        busy = true
        val requestedMode = mode
        val secret = password.toCharArray()
        password = ""
        confirmation = ""
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                if (requestedMode == AuthMode.SIGN_UP) authStore.createAccount(normalizedEmail, secret)
                    .map { true }
                else authStore.authenticate(normalizedEmail, secret)
            }
            secret.fill('\u0000')
            if (result.isSuccess) {
                if (result.getOrThrow()) {
                    success = if (requestedMode == AuthMode.SIGN_UP) "تم إنشاء الحساب بنجاح." else "تم تسجيل الدخول بنجاح."
                    delay(650)
                    busy = false
                    onAuthenticated()
                } else {
                    busy = false
                    error = if (hasAccount) "البريد الإلكتروني أو كلمة المرور غير صحيحة." else "لا يوجد حساب محفوظ على هذا الجهاز. أنشئ حساباً أولاً."
                }
            } else {
                busy = false
                error = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                    ?: "تعذر إكمال العملية بأمان. تحقق من إعدادات الجهاز ثم أعد المحاولة."
            }
        }
    }

    Surface(color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth().widthIn(max = 480.dp).padding(horizontal = 22.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = MaterialTheme.shapes.large
                ) {
                    Icon(
                        if (mode == AuthMode.SIGN_UP) Icons.Outlined.PersonAdd else Icons.Outlined.Lock,
                        contentDescription = null,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                Text("Forgeprom", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Text(
                    if (mode == AuthMode.SIGN_UP) "أنشئ حساباً محلياً للمتابعة" else "سجّل الدخول إلى حسابك المحلي",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )

                if (!hasAccount && mode == AuthMode.SIGN_UP) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Text(
                            "لا يوجد حساب محفوظ بعد على هذا الجهاز. أنشئ حسابك الأول للبدء؛ بيانات الحساب لا تُرسل إلى الإنترنت.",
                            modifier = Modifier.padding(14.dp),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                if (hasAccount) {
                    Text(
                        "يوجد حساب واحد محفوظ على هذا الجهاز.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; emailError = null; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("البريد الإلكتروني") },
                    singleLine = true,
                    isError = emailError != null,
                    supportingText = { emailError?.let { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    textStyle = TextStyle(textDirection = TextDirection.Ltr)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; passwordError = null; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("كلمة المرور") },
                    singleLine = true,
                    isError = passwordError != null,
                    supportingText = { passwordError?.let { Text(it) } },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (mode == AuthMode.SIGN_UP) ImeAction.Next else ImeAction.Done),
                    textStyle = TextStyle(textDirection = TextDirection.Ltr)
                )
                if (mode == AuthMode.SIGN_UP) {
                    OutlinedTextField(
                        value = confirmation,
                        onValueChange = { confirmation = it; confirmationError = null; error = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("تأكيد كلمة المرور") },
                        singleLine = true,
                        isError = confirmationError != null,
                        supportingText = { confirmationError?.let { Text(it) } },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        textStyle = TextStyle(textDirection = TextDirection.Ltr)
                    )
                }

                if (error != null) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                error.orEmpty(),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                            TextButton(onClick = ::submit, enabled = !busy) { Text("إعادة المحاولة") }
                        }
                    }
                }
                if (success != null) Text(
                    success.orEmpty(),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )

                PrimaryActionButton(onClick = ::submit, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Text("جارٍ التحقق…")
                    } else {
                        Icon(
                            if (mode == AuthMode.SIGN_UP) Icons.Outlined.PersonAdd else Icons.Outlined.Lock,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(if (mode == AuthMode.SIGN_UP) "إنشاء الحساب" else "تسجيل الدخول")
                    }
                }
                if (onSkip != null) {
                    TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
                        Text("المتابعة بدون تسجيل دخول")
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "الحساب محلي واختياري على هذا الجهاز؛ عند تسجيل الدخول تُحفظ جلستك تلقائياً فلا تحتاج لإعادة الدخول في كل مرة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}


/** شاشة فتح قفل PIN: تجزئة مملحة محليًا وانتظار متصاعد بعد الفشل. */
@Composable
fun AppLockScreen(container: AppContainer, onUnlocked: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(48.dp))
            Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(48.dp))
            LocalizedText("التطبيق مقفل", style = MaterialTheme.typography.headlineSmall)
            LocalizedText(
                "أدخل رقم PIN المحلي لفتح مشاريعك ومحادثاتك. لا يُرسل الرقم إلى أي جهة.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it.filter { ch -> ch.isDigit() }.take(8) },
                label = { LocalizedText("رقم PIN") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp)
            )
            error?.let {
                LocalizedText(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            PrimaryActionButton(
                enabled = !busy && pin.length in 4..8,
                modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                onClick = {
                    busy = true
                    error = null
                    val candidate = pin.toCharArray()
                    pin = ""
                    scope.launch {
                        val wait = withContext(Dispatchers.IO) {
                            container.appLock.lockoutRemainingSeconds()
                        }
                        if (wait > 0) {
                            candidate.fill('\u0000')
                            busy = false
                            error = "محاولات فاشلة متكررة. انتظر $wait ثانية ثم أعد المحاولة."
                            return@launch
                        }
                        val ok = withContext(Dispatchers.IO) { container.appLock.verify(candidate) }
                        busy = false
                        if (ok) {
                            onUnlocked()
                        } else {
                            val remaining = withContext(Dispatchers.IO) {
                                container.appLock.lockoutRemainingSeconds()
                            }
                            error = if (remaining > 0) {
                                "رقم غير صحيح. انتظر $remaining ثانية قبل المحاولة التالية."
                            } else {
                                "رقم PIN غير صحيح."
                            }
                        }
                    }
                }
            ) { LocalizedText("فتح القفل") }
            LocalizedText(
                "قفل واجهة محلي: يمنع فتح التطبيق، وليس تشفيرًا لقاعدة البيانات.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}
