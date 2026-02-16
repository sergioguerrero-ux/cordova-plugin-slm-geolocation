var exec = require('cordova/exec');

var SLMGeolocation = {

    getCurrentPosition: function (successCallback, errorCallback, options) {
        exec(successCallback, errorCallback, 'SLMGeolocation', 'getCurrentPosition', [options || {}]);
    },

    watchPosition: function (successCallback, errorCallback, options) {
        exec(successCallback, errorCallback, 'SLMGeolocation', 'watchPosition', [options || {}]);
    },

    clearWatch: function (successCallback, errorCallback) {
        exec(successCallback, errorCallback, 'SLMGeolocation', 'clearWatch', []);
    },

    /**
     * Solicita el permiso de ubicación.
     * - Si nunca se pidió: muestra el popup nativo del OS
     * - Si fue denegado (Android): vuelve a pedir o abre Settings si es permanente
     * - Si fue denegado (iOS): abre Settings de la app
     * - Si ya tiene permiso: retorna status "granted"
     *
     * Retorna: { status, openedSettings, message }
     * status: "granted" | "denied" | "deniedPermanently" | "authorizedWhenInUse" | "authorizedAlways"
     */
    requestPermission: function (successCallback, errorCallback) {
        exec(successCallback, errorCallback, 'SLMGeolocation', 'requestPermission', []);
    },

    /**
     * Obtiene el estado actual del permiso de ubicación sin pedir nada.
     * Retorna: { status, locationServicesEnabled, canRequest }
     * iOS: status = "notDetermined" | "denied" | "restricted" | "authorizedWhenInUse" | "authorizedAlways"
     * Android: status = "granted" | "denied" | "deniedPermanently"
     */
    getPermissionStatus: function (successCallback, errorCallback) {
        exec(successCallback, errorCallback, 'SLMGeolocation', 'getPermissionStatus', []);
    },

    /**
     * Abre la configuración de ubicación del dispositivo.
     * Android: abre Location Settings (para activar GPS)
     * iOS: abre Settings de la app
     */
    openLocationSettings: function (successCallback, errorCallback) {
        exec(successCallback, errorCallback, 'SLMGeolocation', 'openLocationSettings', []);
    }
};

module.exports = SLMGeolocation;
