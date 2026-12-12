package gains.platform

import androidx.compose.ui.window.ComposeUIViewController
import gains.ui.App
import kotlin.native.ref.WeakReference
import platform.UIKit.UIViewController

@OptIn(kotlin.experimental.ExperimentalNativeApi::class)
fun MainViewController(): UIViewController {
    lateinit var controller: WeakReference<UIViewController>
    val platform = IosPlatform { checkNotNull(controller.get()) { "The app window has closed." } }
    return ComposeUIViewController { App(platform) }.also { controller = WeakReference(it) }
}
