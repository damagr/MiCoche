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
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

private val PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
private val PROVIDERS = listOf("fused", LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
private const val TIMEOUT_MS = 20_000L
private const val GOOD_METERS = 10

fun canLocate(context: Context) =
    PERMISSIONS.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

/** Devuelve una función que pide el permiso si hace falta y llama a [onResult] con si lo hay. */
@Composable
fun rememberLocationRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(RequestMultiplePermissions()) { onResult(true in it.values) }
    return { if (canLocate(context)) onResult(true) else launcher.launch(PERMISSIONS) }
}

/** Con el permiso «aproximado» el móvil da la posición con cientos de metros o más de error. */
fun canLocatePrecisely(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** Para buscar cerca: la primera posición que haya, aunque sea aproximada o de hace un rato. Null si no hay ninguna. */
suspend fun roughLocation(context: Context): Location? =
    lastLocation(context, 5 * 60_000L)
        ?: withTimeoutOrNull(TIMEOUT_MS) { locations(context).firstOrNull() }
        ?: lastLocation(context, 60 * 60_000L) // en interiores puede no llegar ninguna nueva

/**
 * Para encontrar el coche: espera hasta tener un error de [GOOD_METERS] o menos y, si no llega a tiempo, da la mejor que
 * haya visto. La primera suele venir del wifi y fallar unos 100 m. No usa posiciones antiguas.
 */
suspend fun preciseLocation(context: Context, onBetter: (Location) -> Unit): Location? {
    var best: Location? = null
    withTimeoutOrNull(TIMEOUT_MS) {
        locations(context).filter { it.hasAccuracy() && it.ageMs() < 10_000 }.firstOrNull { location ->
            if (location.accuracy < (best?.accuracy ?: Float.MAX_VALUE)) {
                best = location
                onBetter(location)
            }
            location.accuracy <= GOOD_METERS
        }
    }
    return best
}

private fun Location.ageMs() = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000

/** Posiciones según van llegando, de todos los proveedores a la vez. */
@SuppressLint("MissingPermission") // sin permiso salta SecurityException, que se trata abajo
private fun locations(context: Context) = callbackFlow {
    val manager = context.getSystemService(LocationManager::class.java)
    val listener = LocationListenerCompat { trySend(it) }
    val request = LocationRequestCompat.Builder(1_000).setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build()
    for (provider in PROVIDERS.filter { it in manager.allProviders }) {
        try {
            LocationManagerCompat.requestLocationUpdates(manager, provider, request, ContextCompat.getMainExecutor(context), listener)
        } catch (_: SecurityException) { // el GPS exige ubicación precisa en Android antiguos
        }
    }
    awaitClose { manager.removeUpdates(listener) }
}

@SuppressLint("MissingPermission")
private fun lastLocation(context: Context, maxAgeMs: Long): Location? {
    val manager = context.getSystemService(LocationManager::class.java)
    return PROVIDERS.filter { it in manager.allProviders }.mapNotNull {
        try {
            manager.getLastKnownLocation(it)
        } catch (_: SecurityException) {
            null
        }
    }.filter { it.ageMs() <= maxAgeMs }.minByOrNull { it.ageMs() }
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
