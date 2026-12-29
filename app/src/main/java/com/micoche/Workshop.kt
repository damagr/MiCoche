package com.micoche

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat

private const val PAGE = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/taller/index.html"

/** Coches que hay en assets/taller/coches. */
enum class CarModel(val file: String) {
    A3("a3"),
    GENERIC("generico"),
    ;

    companion object {
        private val A3_NAME = Regex("""\b(a|s|rs) ?3\b""", RegexOption.IGNORE_CASE)

        /** El de su marca y modelo o, si no lo hay, un coche corriente. */
        fun of(vehicle: Vehicle) =
            if (vehicle.make.contains("audi", ignoreCase = true) && A3_NAME.containsMatchIn(vehicle.model)) A3 else GENERIC
    }
}

/**
 * El coche en 3D es una página con three.js incluida en la app (assets/taller); no usa la red.
 * Se conserva mientras la app esté abierta, porque cargar el modelo tarda un par de segundos.
 */
class Workshop(private val context: Context) {
    private var call = ""
    private var web: WebView? = null
    private var ready = false

    val view: WebView get() = web ?: create().also { web = it }

    @SuppressLint("SetJavaScriptEnabled") // solo carga los archivos de la app
    private fun create() = WebView(context).apply {
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context)).build()
        webViewClient = object : WebViewClientCompat() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                loader.shouldInterceptRequest(request.url)

            override fun onPageFinished(view: WebView, url: String) {
                ready = true
                view.evaluateJavascript(call, null)
            }

            // Si el sistema cierra el proceso que dibuja (falta de memoria), se vuelve a crear al entrar en el taller.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                (view.parent as? ViewGroup)?.removeView(view)
                destroy()
                return true
            }
        }
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.blockNetworkLoads = true
        // Con WRAP_CONTENT, que es lo que se pone por defecto, la altura al 100 % de la página vale cero.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        setBackgroundColor(Garage3d.toArgb())
        loadUrl(PAGE)
    }

    fun show(part: CarPart?, highlight: String, paint: String, model: CarModel) {
        val next = "show(${part?.let { "'$it'" }},'$highlight','$paint','${model.file}')"
        if (next == call) return
        call = next
        if (ready) web?.evaluateJavascript(call, null)
    }

    fun destroy() {
        ready = false
        web?.destroy()
        web = null
    }
}

@Composable
fun rememberWorkshop(): Workshop {
    val context = LocalContext.current
    val workshop = remember { Workshop(context) }
    DisposableEffect(workshop) { onDispose { workshop.destroy() } }
    return workshop
}

/** El color de la pieza dice su estado; lo ya hecho va en el color de la app. */
@Composable
fun WorkshopView(workshop: Workshop, vehicle: Vehicle, part: CarPart?, urgency: Urgency?, modifier: Modifier) {
    val highlight = when (urgency) {
        Urgency.OK -> "#6fcf6a"
        Urgency.SOON -> "#ffb01f"
        Urgency.OVERDUE -> "#ff3b26"
        null -> "#ff6a3d"
    }
    AndroidView(
        factory = {
            workshop.view.apply {
                (parent as? ViewGroup)?.removeView(this)
                onResume()
            }
        },
        modifier = modifier.semantics { contentDescription = "Coche en 3D" },
        onRelease = { it.onPause() },
        update = { workshop.show(part, highlight, vehicle.color.hex, CarModel.of(vehicle)) },
    )
}
