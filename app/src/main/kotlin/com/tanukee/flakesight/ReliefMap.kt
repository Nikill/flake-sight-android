package com.tanukee.flakesight

import android.view.View
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps3d.GoogleMap3D
import com.google.android.gms.maps3d.Map3DView
import com.google.android.gms.maps3d.OnMap3DViewReadyCallback
import com.google.android.gms.maps3d.UiControlSettings
import com.google.android.gms.maps3d.model.AltitudeMode
import com.google.android.gms.maps3d.model.Camera
import com.google.android.gms.maps3d.model.CompassControl
import com.google.android.gms.maps3d.model.Glyph
import com.google.android.gms.maps3d.model.LatLngAltitude
import com.google.android.gms.maps3d.model.Map3DMode
import com.google.android.gms.maps3d.model.Marker
import com.google.android.gms.maps3d.model.MarkerOptions
import com.google.android.gms.maps3d.model.PinConfiguration
import com.google.android.gms.maps3d.model.TiltControl
import com.tanukee.flakesight.core.Coordinate
import com.tanukee.flakesight.core.MapRelief
import com.tanukee.flakesight.core.Resort

/** A resort on the relief: a plain pin without a colour, else the colour of its snow and its figure or pictogram. */
internal data class ReliefPin(val resort: Resort, val color: Color?, val inkColor: Color?, val figure: String?)

/**
 * The mountains in 3D, drawn by Google's Maps 3D SDK in place of the flat map
 * it takes its view from and hands it back to. The counterpart of
 * `elevation: .realistic` in iOS's `ResortMapView`, over satellite images: two
 * fingers tilt and turn it, the compass sets north back up.
 *
 * On a selected resort it opens on its slopes, elsewhere on the area the flat
 * map showed. The SDK keeps one view and its pins for the whole app, so the
 * pins are removed with the view.
 */
@Composable
internal fun ReliefMap(
    pins: List<ReliefPin>,
    selectedResort: Resort?,
    onSelect: (String?) -> Unit,
    view: FlatMapView,
    userLocation: Coordinate?,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val height by rememberUpdatedState(maxHeight.value.toDouble())
        val select by rememberUpdatedState(onSelect)
        val context = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        // Hybrid, the satellite images with names: the drawn map is still experimental in this SDK.
        val mapView = remember { Map3DView(context, Map3DMode.HYBRID) }
        var map by remember { mutableStateOf<GoogleMap3D?>(null) }
        val markers = remember { mutableMapOf<String, Marker>() }
        val drawn = remember { mutableMapOf<String, Pair<ReliefPin, Boolean>>() }

        DisposableEffect(mapView, lifecycle) {
            var isDisposed = false
            // The flat map opens again where the relief was left, also when the activity is recreated.
            val handBack = {
                map?.getCamera()?.let { camera ->
                    val zoom = MapRelief.zoom(camera.range ?: MapRelief.MAXIMUM_RANGE_METRES, camera.center.latitude, height)
                    view.camera.position = CameraPosition.fromLatLngZoom(LatLng(camera.center.latitude, camera.center.longitude), zoom.toFloat())
                    view.isFramed = true
                    view.isPositionedByUser = true
                }
            }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_CREATE -> mapView.onCreate(null)
                    Lifecycle.Event.ON_START -> mapView.onStart()
                    Lifecycle.Event.ON_RESUME -> mapView.onResume()
                    Lifecycle.Event.ON_PAUSE -> {
                        handBack()
                        mapView.onPause()
                    }
                    Lifecycle.Event.ON_STOP -> mapView.onStop()
                    else -> Unit
                }
            }
            lifecycle.addObserver(observer)
            mapView.getMap3DViewAsync(object : OnMap3DViewReadyCallback {
                override fun onMap3DViewReady(googleMap3D: GoogleMap3D) = mapView.onMainThread {
                    if (isDisposed) return@onMainThread
                    googleMap3D.setCamera(openingCamera(selectedResort, view, height))
                    googleMap3D.getUiControlSettings()?.setUiControlsPlacement(
                        listOf(CompassControl(), TiltControl()),
                        UiControlSettings.ControlPlacement.TRAILING,
                    )
                    // `true` keeps the SDK from opening its own card on a place, a billed Places request.
                    googleMap3D.setMap3DClickListener {
                        mapView.onMainThread { select(null) }
                        true
                    }
                    map = googleMap3D
                }
            })
            onDispose {
                isDisposed = true
                lifecycle.removeObserver(observer)
                // Otherwise already handed back when the activity paused.
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) handBack()
                markers.values.forEach { it.remove() }
                markers.clear()
                map?.setMap3DClickListener(null)
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
                mapView.onDestroy()
            }
        }

        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())

        // One marker per resort whatever the layer: only the pins that change are drawn again.
        LaunchedEffect(map, pins, selectedResort?.id) {
            val googleMap3D = map ?: return@LaunchedEffect
            pins.forEach { pin ->
                val id = pin.resort.id
                val isSelected = id == selectedResort?.id
                if (drawn[id] == pin to isSelected) return@forEach
                val marker = markers.getOrPut(id) {
                    googleMap3D.addMarker(markerOptions(pin.resort.latitude, pin.resort.longitude)) ?: return@forEach
                }
                marker.setStylePinConfiguration(pin.configuration(isSelected))
                // Named once selected: every name at once would hide the mountains.
                marker.label = if (isSelected) pin.resort.name else ""
                marker.zIndex = if (isSelected) 1 else 0
                marker.setClickListener { mapView.onMainThread { select(id) } }
                drawn[id] = pin to isSelected
            }
        }

        // The SDK has no blue dot of its own.
        DisposableEffect(map, userLocation) {
            val marker = userLocation?.let { user ->
                map?.addMarker(
                    markerOptions(user.latitude, user.longitude).apply {
                        setStyle(PinConfiguration.Builder().setBackgroundColor(USER_BLUE).setBorderColor(WHITE).setGlyph(Glyph.fromColor(WHITE)).build())
                    },
                )
            }
            onDispose { marker?.remove() }
        }
    }
}

/** The slopes of the selected resort, or what the flat map shows. */
private fun openingCamera(selected: Resort?, view: FlatMapView, heightDp: Double): Camera {
    val flat = view.camera.position
    val latitude = selected?.latitude ?: flat.target.latitude
    val longitude = selected?.longitude ?: flat.target.longitude
    val range = MapRelief.range(flat.zoom.toDouble(), latitude, heightDp)
    return Camera(
        LatLngAltitude(latitude, longitude, 0.0),
        flat.bearing.toDouble(),
        MapRelief.TILT_DEGREES,
        0.0,
        if (selected != null) minOf(range, MapRelief.RESORT_RANGE_METRES) else range,
        // On the ground whatever its altitude, which the catalogue does not give for every resort's centre.
        AltitudeMode.RELATIVE_TO_GROUND,
    )
}

private fun markerOptions(latitude: Double, longitude: Double) = MarkerOptions().apply {
    position = LatLngAltitude(latitude, longitude, 0.0)
    altitudeMode = AltitudeMode.CLAMP_TO_GROUND
    // Seen through a ridge, so that turning the map never loses a resort.
    isDrawnWhenOccluded = true
}

private fun ReliefPin.configuration(isSelected: Boolean): PinConfiguration = PinConfiguration.Builder().apply {
    setScale(if (isSelected) 1.4f else 1f)
    setBorderColor(WHITE)
    if (color != null) setBackgroundColor(color.toArgb())
    // A pictogram carries its own colours, on a white pin.
    if (color == null && figure != null) setBackgroundColor(WHITE)
    if (figure != null) {
        setGlyph(Glyph.fromText(figure).apply { inkColor?.let { setColor(it.toArgb()) } })
    } else {
        setGlyph(Glyph.fromColor(WHITE))
    }
}.build()

/** The SDK calls its listeners off the main thread. */
private fun View.onMainThread(action: () -> Unit) {
    post(action)
}

private const val WHITE = 0xFFFFFFFF.toInt()
private const val USER_BLUE = 0xFF1A73E8.toInt()
