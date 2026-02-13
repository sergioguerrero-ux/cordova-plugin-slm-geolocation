package com.slm.geolocation;

import android.Manifest;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Build;
import android.os.Looper;
import android.util.Log;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaPlugin;
import org.apache.cordova.PluginResult;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public class SLMGeolocation extends CordovaPlugin {

    private static final String TAG = "SLMGeolocation";
    private static final int PERMISSION_REQUEST_CURRENT = 100;
    private static final int PERMISSION_REQUEST_WATCH = 101;
    private static final String[] LOCATION_PERMISSIONS = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
    };

    private FusedLocationProviderClient fusedLocationClient;
    private CallbackContext currentPositionCallback;
    private CallbackContext watchCallback;
    private LocationCallback watchLocationCallback;
    private JSONObject pendingOptions;

    @Override
    protected void pluginInitialize() {
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(cordova.getActivity());
    }

    @Override
    public boolean execute(String action, JSONArray args, CallbackContext callbackContext) throws JSONException {
        switch (action) {
            case "getCurrentPosition":
                pendingOptions = args.optJSONObject(0);
                getCurrentPosition(callbackContext);
                return true;
            case "watchPosition":
                pendingOptions = args.optJSONObject(0);
                watchPosition(callbackContext);
                return true;
            case "clearWatch":
                clearWatch(callbackContext);
                return true;
            default:
                return false;
        }
    }

    // ============================================
    // getCurrentPosition
    // ============================================

    private void getCurrentPosition(CallbackContext callbackContext) {
        currentPositionCallback = callbackContext;

        if (!hasLocationPermission()) {
            cordova.requestPermissions(this, PERMISSION_REQUEST_CURRENT, LOCATION_PERMISSIONS);
            return;
        }

        fetchCurrentPosition();
    }

    private void fetchCurrentPosition() {
        try {
            int priority = getHighAccuracy() ? Priority.PRIORITY_HIGH_ACCURACY : Priority.PRIORITY_BALANCED_POWER_ACCURACY;

            fusedLocationClient.getCurrentLocation(priority, null)
                    .addOnSuccessListener(cordova.getActivity(), location -> {
                        if (location != null) {
                            sendPosition(location, currentPositionCallback, false);
                        } else {
                            currentPositionCallback.error("No se pudo obtener la ubicación.");
                        }
                        currentPositionCallback = null;
                    })
                    .addOnFailureListener(cordova.getActivity(), e -> {
                        Log.e(TAG, "getCurrentPosition error: " + e.getMessage());
                        currentPositionCallback.error("Error al obtener ubicación: " + e.getMessage());
                        currentPositionCallback = null;
                    });
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException: " + e.getMessage());
            currentPositionCallback.error("Permiso de ubicación denegado.");
            currentPositionCallback = null;
        }
    }

    // ============================================
    // watchPosition
    // ============================================

    private void watchPosition(CallbackContext callbackContext) {
        watchCallback = callbackContext;

        if (!hasLocationPermission()) {
            cordova.requestPermissions(this, PERMISSION_REQUEST_WATCH, LOCATION_PERMISSIONS);
            return;
        }

        startWatching();
    }

    private void startWatching() {
        try {
            long interval = 5000;
            if (pendingOptions != null && pendingOptions.has("interval")) {
                interval = pendingOptions.optLong("interval", 5000);
            }

            int priority = getHighAccuracy() ? Priority.PRIORITY_HIGH_ACCURACY : Priority.PRIORITY_BALANCED_POWER_ACCURACY;

            LocationRequest locationRequest = new LocationRequest.Builder(priority, interval)
                    .setMinUpdateIntervalMillis(interval / 2)
                    .build();

            watchLocationCallback = new LocationCallback() {
                @Override
                public void onLocationResult(LocationResult locationResult) {
                    if (locationResult == null || watchCallback == null) return;

                    Location location = locationResult.getLastLocation();
                    if (location != null) {
                        sendPosition(location, watchCallback, true);
                    }
                }
            };

            fusedLocationClient.requestLocationUpdates(locationRequest, watchLocationCallback, Looper.getMainLooper());
        } catch (SecurityException e) {
            Log.e(TAG, "SecurityException: " + e.getMessage());
            if (watchCallback != null) {
                watchCallback.error("Permiso de ubicación denegado.");
                watchCallback = null;
            }
        }
    }

    // ============================================
    // clearWatch
    // ============================================

    private void clearWatch(CallbackContext callbackContext) {
        if (watchLocationCallback != null) {
            fusedLocationClient.removeLocationUpdates(watchLocationCallback);
            watchLocationCallback = null;
        }
        watchCallback = null;

        try {
            JSONObject result = new JSONObject();
            result.put("stopped", true);
            callbackContext.success(result);
        } catch (JSONException e) {
            callbackContext.success("Watch cleared");
        }
    }

    // ============================================
    // Permission handling
    // ============================================

    private boolean hasLocationPermission() {
        return cordova.hasPermission(Manifest.permission.ACCESS_FINE_LOCATION);
    }

    @Override
    public void onRequestPermissionResult(int requestCode, String[] permissions, int[] grantResults) throws JSONException {
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;

        if (requestCode == PERMISSION_REQUEST_CURRENT) {
            if (granted) {
                fetchCurrentPosition();
            } else if (currentPositionCallback != null) {
                currentPositionCallback.error("Permiso de ubicación denegado por el usuario.");
                currentPositionCallback = null;
            }
        } else if (requestCode == PERMISSION_REQUEST_WATCH) {
            if (granted) {
                startWatching();
            } else if (watchCallback != null) {
                watchCallback.error("Permiso de ubicación denegado por el usuario.");
                watchCallback = null;
            }
        }
    }

    // ============================================
    // Helpers
    // ============================================

    private boolean getHighAccuracy() {
        return pendingOptions != null && pendingOptions.optBoolean("enableHighAccuracy", false);
    }

    private void sendPosition(Location location, CallbackContext callback, boolean keepCallback) {
        try {
            JSONObject pos = new JSONObject();
            pos.put("latitude", location.getLatitude());
            pos.put("longitude", location.getLongitude());
            pos.put("altitude", location.getAltitude());
            pos.put("accuracy", location.getAccuracy());
            pos.put("altitudeAccuracy", location.hasVerticalAccuracy() ? location.getVerticalAccuracyMeters() : -1);
            pos.put("heading", location.getBearing());
            pos.put("speed", location.getSpeed());
            pos.put("timestamp", location.getTime());

            PluginResult result = new PluginResult(PluginResult.Status.OK, pos);
            result.setKeepCallback(keepCallback);
            callback.sendPluginResult(result);
        } catch (JSONException e) {
            Log.e(TAG, "JSON error: " + e.getMessage());
            callback.error("Error construyendo resultado: " + e.getMessage());
        }
    }
}
