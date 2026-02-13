var exec = require('cordova/exec');

var SLMGeolocation = {

    /**
     * Obtiene la posición actual del dispositivo.
     * @param {Function} successCallback - Recibe objeto con:
     *   { latitude, longitude, altitude, accuracy, altitudeAccuracy, heading, speed, timestamp }
     * @param {Function} errorCallback - Recibe string con mensaje de error
     * @param {Object} [options] - Opciones: { enableHighAccuracy: boolean, timeout: number }
     */
    getCurrentPosition: function (successCallback, errorCallback, options) {
        exec(successCallback, errorCallback, 'SLMGeolocation', 'getCurrentPosition', [options || {}]);
    },

    /**
     * Inicia tracking continuo de posición.
     * El successCallback se ejecuta cada vez que cambia la ubicación.
     * @param {Function} successCallback - Recibe objeto de posición en cada actualización
     * @param {Function} errorCallback - Recibe string con mensaje de error
     * @param {Object} [options] - Opciones: { enableHighAccuracy: boolean, interval: number }
     */
    watchPosition: function (successCallback, errorCallback, options) {
        exec(successCallback, errorCallback, 'SLMGeolocation', 'watchPosition', [options || {}]);
    },

    /**
     * Detiene el tracking continuo de posición.
     * @param {Function} successCallback - Confirmación de que se detuvo el tracking
     * @param {Function} errorCallback - Recibe string con mensaje de error
     */
    clearWatch: function (successCallback, errorCallback) {
        exec(successCallback, errorCallback, 'SLMGeolocation', 'clearWatch', []);
    }
};

module.exports = SLMGeolocation;
