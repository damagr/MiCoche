package com.micoche

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat

private const val PAGE = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/taller/index.html"

/**
 * El coche en 3D es una página con three.js incluida en la app (assets/taller); no usa la red. El modelo es el del
 * catálogo si el coche está en él y, si no o mientras se baja, uno sin marca de su tipo.
 * Se conserva mientras la app esté abierta, porque cargar el modelo tarda un par de segundos.
 */
class Workshop(private val context: Context) {
    private var call = ""
    private var web: WebView? = null
    private var ready = false
    val catalog = Catalog(context)

    /** Vehículo buscado y su modelo del catálogo. */
    private var found by mutableStateOf<Pair<Vehicle, CatalogModel?>?>(null)

    suspend fun find(vehicle: Vehicle) {
        val local = catalog.local(vehicle)
        found = vehicle to local
        val latest = catalog.fetch(vehicle)
        if (latest != null && latest != local) found = vehicle to latest
    }

    val view: WebView get() = web ?: create().also { web = it }

    @SuppressLint("SetJavaScriptEnabled") // solo carga los archivos de la app
    private fun create() = WebView(context).apply {
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .addPathHandler("/modelos/", WebViewAssetLoader.InternalStoragePathHandler(context, catalog.dir)).build()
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

    /** [work] es el mantenimiento que se señala, o vacío. */
    fun show(vehicle: Vehicle, work: String, highlight: String) {
        val (searched, model) = found ?: return
        if (searched != vehicle) return // se está buscando
        val file = model?.id ?: vehicle.generic()
        val part = CarPart.of(work)?.let { "'$it'" }
        val end = CarEnd.of(work)?.let { "'$it'" }
        val next = "show($part,'$highlight','${vehicle.color.hex}','$file',${model?.axes},$end)"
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
@SuppressLint("ClickableViewAccessibility") // solo mira el gesto: lo sigue atendiendo la página
@Composable
fun WorkshopView(workshop: Workshop, vehicle: Vehicle, work: String, urgency: Urgency?, modifier: Modifier) {
    val highlight = when (urgency) {
        Urgency.OK -> "#6fcf6a"
        Urgency.SOON -> "#ffb01f"
        Urgency.OVERDUE -> "#ff3b26"
        null -> "#ff6a3d"
    }
    LaunchedEffect(vehicle) { workshop.find(vehicle) }
    AndroidView(
        factory = {
            workshop.view.apply {
                (parent as? ViewGroup)?.removeView(this)
                onResume()
                // Al girar el coche, que no se desplace también la pantalla.
                setOnTouchListener { view, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) view.parent?.requestDisallowInterceptTouchEvent(true)
                    false
                }
            }
        },
        modifier = modifier.semantics { contentDescription = "${vehicle.type.label} en 3D" },
        onRelease = { it.onPause() },
        update = { workshop.show(vehicle, work, highlight) },
    )
}
