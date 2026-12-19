package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

const val NO_EXTRACT_PRIVATE_IME_OPTION = "flagNoExtractUi"

/**
 * Builds [KeyboardOptions] with platform extract UI disabled (`flagNoExtractUi`)
 * so focusing inputs never triggers full-screen keyboard takeover.
 */
fun noExtractKeyboardOptions(
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    autoCorrectEnabled: Boolean? = null,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None
): KeyboardOptions = KeyboardOptions(
    capitalization = capitalization,
    autoCorrectEnabled = autoCorrectEnabled,
    keyboardType = keyboardType,
    imeAction = imeAction,
    platformImeOptions = PlatformImeOptions(NO_EXTRACT_PRIVATE_IME_OPTION)
)

/**
 * Forces Android's [EditorInfo.IME_FLAG_NO_EXTRACT_UI] and [EditorInfo.IME_FLAG_NO_FULLSCREEN]
 * flags on the platform input connection so IMEs never cover the app screen.
 */
fun applyNoExtractFlags(outAttrs: EditorInfo) {
    outAttrs.imeOptions = outAttrs.imeOptions or
        EditorInfo.IME_FLAG_NO_EXTRACT_UI or
        EditorInfo.IME_FLAG_NO_FULLSCREEN
}

/**
 * Intercepts all Compose platform text input requests inside [content] to guarantee
 * `IME_FLAG_NO_EXTRACT_UI` and `IME_FLAG_NO_FULLSCREEN` are applied on every field.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NoExtractImeContainer(
    content: @Composable () -> Unit
) {
    val noExtractInterceptor = remember {
        PlatformTextInputInterceptor { request, nextHandler ->
            nextHandler.startInputMethod { outAttrs ->
                val connection = request.createInputConnection(outAttrs)
                applyNoExtractFlags(outAttrs)
                connection
            }
        }
    }
    InterceptPlatformTextInput(
        interceptor = noExtractInterceptor,
        content = content
    )
}

/**
 * Ensures predictable edge-to-edge soft-input resizing across API 24..36 without needing
 * edits to protected MainActivity.kt or AndroidManifest.xml.
 */
@Composable
fun ConfigurePredictableSoftInput() {
    val view = LocalView.current
    if (!view.isInEditMode) {
        val window = remember(view) { view.context.findHostingActivity()?.window }
        SideEffect {
            if (window != null) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                @Suppress("DEPRECATION")
                val adjustResize = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                val currentMode = window.attributes.softInputMode
                if ((currentMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST) != adjustResize) {
                    val preservedStateBits = currentMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()
                    window.setSoftInputMode(preservedStateBits or adjustResize)
                }
            }
        }
    }
}

private tailrec fun Context.findHostingActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostingActivity()
    else -> null
}

/**
 * Measures any top/bottom padding already applied by an ancestor (such as MainActivity's
 * Scaffold using `WindowInsets.safeDrawing` without calling `consumeWindowInsets`),
 * and consumes those insets so child `imePadding()` and nested `Scaffold`/`TopAppBar`
 * never double-pad or collapse scrollable viewports when the IME opens.
 */
@Composable
fun Modifier.consumeAncestorWindowInsets(): Modifier {
    val view = LocalView.current
    val density = LocalDensity.current
    var alreadyInsetTopDp by remember { mutableStateOf(0.dp) }
    var alreadyInsetBottomDp by remember { mutableStateOf(0.dp) }

    return this
        .onGloballyPositioned { coords ->
            val rootHeight = view.height
            if (rootHeight > 0 && coords.isAttached) {
                val posInRoot = coords.positionInRoot()
                val topPx = posInRoot.y.coerceAtLeast(0f)
                val bottomEdgePx = posInRoot.y + coords.size.height
                val bottomPx = (rootHeight.toFloat() - bottomEdgePx).coerceAtLeast(0f)
                with(density) {
                    val topDp = topPx.toDp()
                    val bottomDp = bottomPx.toDp()
                    if (abs(topDp.value - alreadyInsetTopDp.value) > 0.5f) {
                        alreadyInsetTopDp = topDp
                    }
                    if (abs(bottomDp.value - alreadyInsetBottomDp.value) > 0.5f) {
                        alreadyInsetBottomDp = bottomDp
                    }
                }
            }
        }
        .consumeWindowInsets(
            PaddingValues(
                top = alreadyInsetTopDp,
                bottom = alreadyInsetBottomDp
            )
        )
}

/**
 * Automatically scrolls the focused text field cleanly above the soft keyboard via [BringIntoViewRequester].
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.bringIntoViewOnFocus(
    requester: BringIntoViewRequester,
    coroutineScope: CoroutineScope
): Modifier = this
    .bringIntoViewRequester(requester)
    .onFocusChanged { focusState ->
        if (focusState.isFocused) {
            coroutineScope.launch {
                requester.bringIntoView()
            }
        }
    }
