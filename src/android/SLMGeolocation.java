package com.slm.geolocation;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.net.Uri;
import android.os.Build;
import android.os.Looper;
import android.provider.Settings;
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
    private static final int PERMISSION_REQUEST_EXPLICIT = 102;
    private static final String[] LOCATION_PERMISSIONS = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
    };

    private FusedLocationProviderClient fusedLocationClient;
    private CallbackContext currentPositionCallback;
    private CallbackContext watchCallback;
    private CallbackContext permissionCallback;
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
            case "requestPermission":
                requestPermission(callbackContext);
                return true;
            case "getPermissionStatus":
                getPermissionStatus(callbackContext);
                return true;
            case "openLocationSettings":
                openLocationSettings(callbackContext);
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
            // Intentar primero con ubicacion cacheada (instantaneo)
            fusedLocationClient.getLastLocation()
                    .addOnSuccessListener(cordova.getActivity(), cachedLocation -> {
                        if (cachedLocation != null) {
                            // Ubicacion cacheada disponible y reciente (menos de 60s)
                            long age = System.currentTimeMillis() - cachedLocation.getTime();
                            if (age < 60000) {
                                Log.d(TAG, "Using cached location (age=" + age + "ms)");
                                sendPosition(cachedLocation, currentPositionCallback, false);
                                currentPositionCallback = null;
                                return;
                            }
                        }

                        // Sin cache reciente, pedir ubicacion fresca
                        Log.d(TAG, "No recent cached location, requesting fresh...");
                        int priority = getHighAccuracy() ? Priority.PRIORITY_HIGH_ACCURACY : Priority.PRIORITY_LOW_POWER;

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
                    })
                    .addOnFailureListener(cordova.getActivity(), e -> {
                        Log.e(TAG, "getLastLocation error: " + e.getMessage());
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
    // requestPermission
    // ============================================

    private void requestPermission(CallbackContext callbackContext) {
        if (hasLocationPermission()) {
            // Ya tiene permiso
            try {
                JSONObject result = new JSONObject();
                result.put("status", "granted");
                result.put("openedSettings", false);
                result.put("message", "Permiso de ubicación ya concedido");
                callbackContext.success(result);
            } catch (JSONException e) {
                callbackContext.error(e.getMessage());
            }
            return;
        }

        // Verificar si debemos mostrar el rationale (fue denegado antes pero puede reintentar)
        boolean shouldShowRationale = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            shouldShowRationale = cordova.getActivity()
                .shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION);
        }

        // Si nunca se pidió O si se puede volver a pedir → mostrar popup nativo
        // Si shouldShowRationale es false Y no tiene permiso → "Don't ask again" → abrir Settings
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            // Pre-Marshmallow: permisos se dan en install
            try {
                JSONObject result = new JSONObject();
                result.put("status", hasLocationPermission() ? "granted" : "denied");
                result.put("openedSettings", false);
                result.put("message", "Pre-Android 6.0");
                callbackContext.success(result);
            } catch (JSONException e) {
                callbackContext.error(e.getMessage());
            }
            return;
        }

        // Guardar callback y pedir permiso
        permissionCallback = callbackContext;
        cordova.requestPermissions(this, PERMISSION_REQUEST_EXPLICIT, LOCATION_PERMISSIONS);
    }

    // ============================================
    // getPermissionStatus
    // ============================================

    private void getPermissionStatus(CallbackContext callbackContext) {
        try {
            boolean hasPermission = hasLocationPermission();

            // Verificar si location services está habilitado
            android.location.LocationManager locationManager =
                (android.location.LocationManager) cordova.getActivity()
                    .getSystemService(android.content.Context.LOCATION_SERVICE);
            boolean gpsEnabled = locationManager.isProviderEnabled(
                android.location.LocationManager.GPS_PROVIDER);
            boolean networkEnabled = locationManager.isProviderEnabled(
                android.location.LocationManager.NETWORK_PROVIDER);

            String status;
            if (hasPermission) {
                status = "granted";
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                       cordova.getActivity().shouldShowRequestPermissionRationale(
                           Manifest.permission.ACCESS_FINE_LOCATION)) {
                status = "denied";  // Denied but can ask again
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                status = "deniedPermanently"; // "Don't ask again" or never asked
            } else {
                status = hasPermission ? "granted" : "denied";
            }

            JSONObject result = new JSONObject();
            result.put("status", status);
            result.put("locationServicesEnabled", gpsEnabled || networkEnabled);
            result.put("gpsEnabled", gpsEnabled);
            result.put("networkLocationEnabled", networkEnabled);
            result.put("canRequest", !hasPermission && (
                Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                !status.equals("deniedPermanently")
            ));

            callbackContext.success(result);

        } catch (Exception e) {
            callbackContext.error("Error: " + e.getMessage());
        }
    }

    // ============================================
    // openLocationSettings
    // ============================================

    private void openLocationSettings(CallbackContext callbackContext) {
        try {
            // Abrir la configuración de ubicación del dispositivo
            Intent intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
            cordova.getActivity().startActivity(intent);

            JSONObject result = new JSONObject();
            result.put("opened", true);
            result.put("message", "Se abrió la configuración de ubicación");
            callbackContext.success(result);

        } catch (Exception e) {
            // Fallback: abrir configuración general de la app
            try {
                Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                intent.setData(Uri.fromParts("package",
                    cordova.getActivity().getPackageName(), null));
                cordova.getActivity().startActivity(intent);

                JSONObject result = new JSONObject();
                result.put("opened", true);
                result.put("message", "Se abrió la configuración de la app");
                callbackContext.success(result);
            } catch (Exception e2) {
                callbackContext.error("No se pudo abrir configuración: " + e2.getMessage());
            }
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
        } else if (requestCode == PERMISSION_REQUEST_EXPLICIT) {
            if (permissionCallback != null) {
                if (granted) {
                    JSONObject result = new JSONObject();
                    result.put("status", "granted");
                    result.put("openedSettings", false);
                    result.put("message", "Permiso concedido");
                    permissionCallback.success(result);
                } else {
                    // Verificar si es "Don't ask again"
                    boolean shouldShowRationale = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                        cordova.getActivity().shouldShowRequestPermissionRationale(
                            Manifest.permission.ACCESS_FINE_LOCATION);

                    if (!shouldShowRationale) {
                        // "Don't ask again" → abrir Settings
                        try {
                            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            intent.setData(Uri.fromParts("package",
                                cordova.getActivity().getPackageName(), null));
                            cordova.getActivity().startActivity(intent);
                        } catch (Exception e) {
                            Log.e(TAG, "Error opening settings: " + e.getMessage());
                        }

                        JSONObject result = new JSONObject();
                        result.put("status", "deniedPermanently");
                        result.put("openedSettings", true);
                        result.put("message", "Permiso denegado permanentemente. Se abrió Configuración.");
                        permissionCallback.success(result);
                    } else {
                        JSONObject result = new JSONObject();
                        result.put("status", "denied");
                        result.put("openedSettings", false);
                        result.put("message", "Permiso denegado por el usuario");
                        permissionCallback.success(result);
                    }
                }
                permissionCallback = null;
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
