package com.forgeprom.studio.ui.screens

import com.forgeprom.studio.ui.components.showAppNotice

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.security.ApiKeyStore
import com.forgeprom.studio.domain.EndpointPolicy
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.SectionCard
import com.forgeprom.studio.ui.i18n.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * قسم مفاتيح API — وجهة واحدة داخل مركز المحركات والمزودين والمفاتيح
 * (ModelsScreen)، بدل تشتتها بين الإعدادات والمزودين والمحركات.
 * حالة التشفير المعروضة هي الحالة الحقيقية من ApiKeyStore.isEncrypted.
 */
@Composable
fun ApiKeysSection(container: AppContainer, onSaved: () -> Unit = {}) {
    val context = LocalContext.current
    var geminiKey by remember { mutableStateOf("") }
    var openAiKey by remember { mutableStateOf("") }
    var anthropicKey by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf(ApiKeyStore.DEFAULT_OPENAI_URL) }
    var anthropicBaseUrl by remember { mutableStateOf(ApiKeyStore.DEFAULT_ANTHROPIC_URL) }
    var anthropicBaseUrlError by remember { mutableStateOf<String?>(null) }
    var baseUrlError by remember { mutableStateOf<String?>(null) }
    var model by remember { mutableStateOf(ApiKeyStore.DEFAULT_OPENAI_MODEL) }
    var anthropicModel by remember { mutableStateOf(ApiKeyStore.DEFAULT_ANTHROPIC_MODEL) }

    LaunchedEffect(Unit) {
        // قراءات التخزين المشفر على IO، لا داخل التركيب.
        val stored = withContext(Dispatchers.IO) {
            listOf(
                container.apiKeys.openAiBaseUrl(), container.apiKeys.openAiModel(),
                container.apiKeys.anthropicBaseUrl(), container.apiKeys.anthropicModel()
            )
        }
        baseUrl = stored[0]; model = stored[1]
        anthropicBaseUrl = stored[2]; anthropicModel = stored[3]
    }

    SectionCard(
        if (container.apiKeys.isEncrypted) "مفاتيح API (تُحفظ مشفّرة على الجهاز)"
        else "مفاتيح API",
        icon = Icons.Outlined.Key
    ) {
        if (!container.apiKeys.isEncrypted) {
            Text(
                "تعذّر التشفير على هذا الجهاز: المفاتيح تُحفظ في الذاكرة فقط وتضيع عند إغلاق التطبيق.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        OutlinedTextField(
            value = geminiKey,
            onValueChange = { geminiKey = it },
            label = { Text("مفتاح Gemini") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = openAiKey,
            onValueChange = { openAiKey = it },
            label = { Text("مفتاح OpenAI أو مزود متوافق") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = anthropicKey,
            onValueChange = { anthropicKey = it },
            label = { Text("مفتاح Anthropic Claude") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = anthropicBaseUrl,
            onValueChange = { anthropicBaseUrl = it; anthropicBaseUrlError = null },
            label = { Text("عنوان Anthropic الأساسي") },
            isError = anthropicBaseUrlError != null,
            supportingText = {
                Text(anthropicBaseUrlError ?: "HTTPS إلزامي. HTTP مسموح فقط للتطوير المحلي.")
            },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = anthropicModel,
            onValueChange = { anthropicModel = it },
            label = { Text("اسم نموذج Anthropic") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it; baseUrlError = null },
            label = { Text("عنوان المزود الأساسي") },
            isError = baseUrlError != null,
            supportingText = {
                Text(baseUrlError ?: "HTTPS إلزامي. HTTP مسموح فقط للتطوير المحلي.")
            },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("اسم النموذج") },
            modifier = Modifier.fillMaxWidth()
        )
        PrimaryActionButton(onClick = {
            val policyError = EndpointPolicy.validateBaseUrl(baseUrl)
            val anthropicPolicyError = EndpointPolicy.validateBaseUrl(anthropicBaseUrl)
            if (policyError != null) {
                baseUrlError = policyError
                return@PrimaryActionButton
            }
            if (anthropicPolicyError != null) {
                anthropicBaseUrlError = anthropicPolicyError
                return@PrimaryActionButton
            }
            baseUrlError = null
            anthropicBaseUrlError = null
            if (geminiKey.isNotBlank()) container.apiKeys.setGeminiKey(geminiKey.trim())
            if (openAiKey.isNotBlank()) container.apiKeys.setOpenAiKey(openAiKey.trim())
            if (anthropicKey.isNotBlank()) container.apiKeys.setAnthropicKey(anthropicKey.trim())
            container.apiKeys.setOpenAiBaseUrl(baseUrl.trim())
            container.apiKeys.setOpenAiModel(model.trim())
            container.apiKeys.setAnthropicBaseUrl(anthropicBaseUrl.trim())
            container.apiKeys.setAnthropicModel(anthropicModel.trim())
            geminiKey = ""
            openAiKey = ""
            anthropicKey = ""
            onSaved()
            context.showAppNotice(if (container.apiKeys.isEncrypted) "تم الحفظ المشفر" else "حُفظ مؤقتًا في الذاكرة فقط لتعذر التشفير — ستضيع المفاتيح عند إغلاق التطبيق", long = true)
        }) {
            Icon(Icons.Outlined.Save, contentDescription = null)
            Text("حفظ", modifier = Modifier.padding(start = 8.dp))
        }
        Text(
            "لا تُعرض المفاتيح المحفوظة — الحقول فارغة افتراضياً. اتركها فارغة للاحتفاظ بالقيم الحالية.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
