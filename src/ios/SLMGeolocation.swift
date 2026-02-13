import CoreLocation

@objc(SLMGeolocation) class SLMGeolocation: CDVPlugin, CLLocationManagerDelegate {

    private var locationManager: CLLocationManager?
    private var currentPositionCallbackId: String?
    private var watchCallbackId: String?
    private var pendingAction: String?

    override func pluginInitialize() {
        locationManager = CLLocationManager()
        locationManager?.delegate = self
        locationManager?.desiredAccuracy = kCLLocationAccuracyBest
    }

    // MARK: - getCurrentPosition

    @objc(getCurrentPosition:)
    func getCurrentPosition(command: CDVInvokedUrlCommand) {
        currentPositionCallbackId = command.callbackId

        let options = command.argument(at: 0) as? [String: Any] ?? [:]
        if let highAccuracy = options["enableHighAccuracy"] as? Bool, highAccuracy {
            locationManager?.desiredAccuracy = kCLLocationAccuracyBest
        } else {
            locationManager?.desiredAccuracy = kCLLocationAccuracyHundredMeters
        }

        let status = CLLocationManager.authorizationStatus()

        if status == .notDetermined {
            pendingAction = "getCurrentPosition"
            locationManager?.requestWhenInUseAuthorization()
        } else if status == .denied || status == .restricted {
            sendError("Permiso de ubicación denegado. Actívalo en Configuración.", callbackId: command.callbackId)
            currentPositionCallbackId = nil
        } else {
            locationManager?.requestLocation()
        }
    }

    // MARK: - watchPosition

    @objc(watchPosition:)
    func watchPosition(command: CDVInvokedUrlCommand) {
        watchCallbackId = command.callbackId

        let options = command.argument(at: 0) as? [String: Any] ?? [:]
        if let highAccuracy = options["enableHighAccuracy"] as? Bool, highAccuracy {
            locationManager?.desiredAccuracy = kCLLocationAccuracyBest
        } else {
            locationManager?.desiredAccuracy = kCLLocationAccuracyHundredMeters
        }

        let distanceFilter = options["distanceFilter"] as? Double ?? 10.0
        locationManager?.distanceFilter = distanceFilter

        let status = CLLocationManager.authorizationStatus()

        if status == .notDetermined {
            pendingAction = "watchPosition"
            locationManager?.requestWhenInUseAuthorization()
        } else if status == .denied || status == .restricted {
            sendError("Permiso de ubicación denegado. Actívalo en Configuración.", callbackId: command.callbackId)
            watchCallbackId = nil
        } else {
            locationManager?.startUpdatingLocation()
        }
    }

    // MARK: - clearWatch

    @objc(clearWatch:)
    func clearWatch(command: CDVInvokedUrlCommand) {
        locationManager?.stopUpdatingLocation()
        watchCallbackId = nil

        let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: ["stopped": true])
        commandDelegate.send(result, callbackId: command.callbackId)
    }

    // MARK: - CLLocationManagerDelegate

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let location = locations.last else { return }
        let positionData = buildPositionData(location)

        // Single request (getCurrentPosition)
        if let callbackId = currentPositionCallbackId {
            let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: positionData)
            commandDelegate.send(result, callbackId: callbackId)
            currentPositionCallbackId = nil
        }

        // Continuous tracking (watchPosition)
        if let callbackId = watchCallbackId {
            let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: positionData)
            result?.setKeepCallbackAs(true)
            commandDelegate.send(result, callbackId: callbackId)
        }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        let msg = error.localizedDescription

        if let callbackId = currentPositionCallbackId {
            sendError(msg, callbackId: callbackId)
            currentPositionCallbackId = nil
        }
        if let callbackId = watchCallbackId {
            sendError(msg, callbackId: callbackId)
            watchCallbackId = nil
        }
    }

    // Compatible con iOS 11+ (usa el delegate method antiguo)
    func locationManager(_ manager: CLLocationManager, didChangeAuthorization status: CLAuthorizationStatus) {
        guard status == .authorizedWhenInUse || status == .authorizedAlways else { return }

        if pendingAction == "getCurrentPosition" && currentPositionCallbackId != nil {
            manager.requestLocation()
        }
        if pendingAction == "watchPosition" && watchCallbackId != nil {
            manager.startUpdatingLocation()
        }
        pendingAction = nil
    }

    // MARK: - Helpers

    private func buildPositionData(_ location: CLLocation) -> [String: Any] {
        return [
            "latitude": location.coordinate.latitude,
            "longitude": location.coordinate.longitude,
            "altitude": location.altitude,
            "accuracy": location.horizontalAccuracy,
            "altitudeAccuracy": location.verticalAccuracy,
            "heading": location.course,
            "speed": location.speed,
            "timestamp": Int64(location.timestamp.timeIntervalSince1970 * 1000)
        ]
    }

    private func sendError(_ message: String, callbackId: String) {
        let result = CDVPluginResult(status: CDVCommandStatus_ERROR, messageAs: message)
        commandDelegate.send(result, callbackId: callbackId)
    }
}
