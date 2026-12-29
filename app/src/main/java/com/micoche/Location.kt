package com.micoche

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.coroutines.resume

private val PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
private const val TIMEOUT_MS = 20_000L

fun canLocate(context: Context) =
    PERMISSIONS.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

/** Devuelve una función que pide el permiso si hace falta y llama a [onResult] con si lo hay. */
@Composable
fun rememberLocationRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(RequestMultiplePermissions()) { onResult(true in it.values) }
    return { if (canLocate(context)) onResult(true) else launcher.launch(PERMISSIONS) }
}

/** Posición actual, o null si está desactivada o no se consigue. No usa posiciones antiguas. */
suspend fun currentLocation(context: Context): Location? =
    firstFix(context, listOf("fused", LocationManager.GPS_PROVIDER))
        ?: firstFix(context, listOf(LocationManager.NETWORK_PROVIDER)) // menos precisa

/** Pregunta a todos a la vez y se queda con el primero que responda. */
private suspend fun firstFix(context: Context, providers: List<String>): Location? {
    val manager = context.getSystemService(LocationManager::class.java)
    val enabled = providers.filter { it in manager.allProviders && manager.isProviderEnabled(it) }
    return withTimeoutOrNull(TIMEOUT_MS) {
        channelFlow { enabled.forEach { launch { ask(context, manager, it)?.let { send(it) } } } }.firstOrNull()
    }
}

@SuppressLint("MissingPermission") // sin permiso salta SecurityException, que se trata abajo
private suspend fun ask(context: Context, manager: LocationManager, provider: String): Location? =
    suspendCancellableCoroutine { continuation ->
        val signal = CancellationSignal()
        continuation.invokeOnCancellation { signal.cancel() }
        try {
            LocationManagerCompat.getCurrentLocation(
                manager, provider, signal, ContextCompat.getMainExecutor(context),
            ) { if (continuation.isActive) continuation.resume(it) }
        } catch (_: SecurityException) { // el GPS exige ubicación precisa en Android antiguos
            continuation.resume(null)
        }
    }

/** Código INE de la provincia (los dos primeros dígitos del código postal). Bloquea: llamar fuera del hilo principal. */
fun provinceAt(context: Context, location: Location): Int? = try {
    @Suppress("DEPRECATION") // la versión nueva exige Android 13
    Geocoder(context, SPAIN).getFromLocation(location.latitude, location.longitude, 5).orEmpty()
        .filter { it.countryCode == "ES" }
        .firstNotNullOfOrNull { address -> address.postalCode?.take(2)?.toIntOrNull()?.takeIf { it in 1..52 } }
} catch (_: IOException) {
    null
}

/** Abre la app de mapas del móvil. Devuelve false si no hay ninguna. */
fun openMap(context: Context, latitude: Double, longitude: Double, label: String): Boolean = try {
    val place = Uri.encode("$latitude,$longitude($label)")
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$latitude,$longitude?q=$place")))
    true
} catch (_: ActivityNotFoundException) {
    false
}
