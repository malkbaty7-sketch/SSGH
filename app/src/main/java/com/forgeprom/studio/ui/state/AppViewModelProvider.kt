package com.forgeprom.studio.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.forgeprom.studio.ForgepromApp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.cinematic.CinematicStudioViewModel

/** One ViewModel factory per app container; features receive explicit dependencies. */
class AppViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(GenerationViewModel::class.java) -> GenerationViewModel(container) as T
        modelClass.isAssignableFrom(ProjectsViewModel::class.java) -> ProjectsViewModel(container) as T
        modelClass.isAssignableFrom(EditorViewModel::class.java) -> EditorViewModel(container) as T
        modelClass.isAssignableFrom(ConversationsViewModel::class.java) -> ConversationsViewModel(container) as T
        modelClass.isAssignableFrom(ProjectChatViewModel::class.java) -> ProjectChatViewModel(container) as T
        modelClass.isAssignableFrom(StoryBooksViewModel::class.java) -> StoryBooksViewModel(container) as T
        modelClass.isAssignableFrom(CinematicStudioViewModel::class.java) -> CinematicStudioViewModel(container) as T
        else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
    }
}

@Composable
fun appContainer(): AppContainer {
    val context = LocalContext.current.applicationContext
    return remember(context) { (context as ForgepromApp).container }
}

@Composable
inline fun <reified T : ViewModel> appViewModel(container: AppContainer): T {
    val factory = remember(container) { AppViewModelFactory(container) }
    return viewModel(factory = factory)
}

/** Unified loading/error/content wrapper for non-Compose callers. */
data class ScreenError(val message: String, val retryable: Boolean = true)
