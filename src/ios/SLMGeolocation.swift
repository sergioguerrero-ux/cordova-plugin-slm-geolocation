import CoreLocation
import UIKit

@objc(SLMGeolocation) class SLMGeolocation: CDVPlugin, CLLocationManagerDelegate {

    private var locationManager: CLLocationManager?
    private var currentPositionCallbackId: String?
    private var watchCallbackId: String?
    private var permissionCallbackId: String?
    private var pendingAction: String?

    private var isOneShot = false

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
            locationManager?.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
        }

        let status = CLLocationManager.authorizationStatus()

        if status == .notDetermined {
            pendingAction = "getCurrentPosition"
            locationManager?.requestWhenInUseAuthorization()
        } else if status == .denied || status == .restricted {
            sendError("Permiso de ubicación denegado. Actívalo en Configuración.", callbackId: command.callbackId)
            currentPositionCallbackId = nil
        } else {
            // startUpdatingLocation es mucho mas rapido que requestLocation
            // porque retorna la primera ubicacion disponible (incluso cacheada)
            // en vez de esperar a que cumpla el desiredAccuracy
            isOneShot = true
            locationManager?.startUpdatingLocation()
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

    // MARK: - requestPermission

    @objc(requestPermission:)
    func requestPermission(command: CDVInvokedUrlCommand) {
        let status = CLLocationManager.authorizationStatus()

        switch status {
        case .notDetermined:
            // Primer intento: mostrar popup nativo
            permissionCallbackId = command.callbackId
            pendingAction = "requestPermission"
            locationManager?.requestWhenInUseAuthorization()

        case .denied, .restricted:
            // Ya fue denegado: abrir Settings de la app
            if let settingsUrl = URL(string: UIApplication.openSettingsURLString) {
                DispatchQueue.main.async {
                    UIApplication.shared.open(settingsUrl)
                }
            }

            let info: [String: Any] = [
                "status": "denied",
                "openedSettings": true,
                "message": "Permiso denegado. Se abrió Configuración para que lo actives manualmente."
            ]
            let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: info)
            commandDelegate.send(result, callbackId: command.callbackId)

        case .authorizedWhenInUse:
            let info: [String: Any] = [
                "status": "authorizedWhenInUse",
                "openedSettings": false,
                "message": "Permiso ya concedido (en uso)"
            ]
            let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: info)
            commandDelegate.send(result, callbackId: command.callbackId)

        case .authorizedAlways:
            let info: [String: Any] = [
                "status": "authorizedAlways",
                "openedSettings": false,
                "message": "Permiso ya concedido (siempre)"
            ]
            let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: info)
            commandDelegate.send(result, callbackId: command.callbackId)

        @unknown default:
            let info: [String: Any] = [
                "status": "unknown",
                "openedSettings": false,
                "message": "Estado desconocido"
            ]
            let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: info)
            commandDelegate.send(result, callbackId: command.callbackId)
        }
    }

    // MARK: - getPermissionStatus

    @objc(getPermissionStatus:)
    func getPermissionStatus(command: CDVInvokedUrlCommand) {
        let status = CLLocationManager.authorizationStatus()
        let locationServicesEnabled = CLLocationManager.locationServicesEnabled()

        var statusString = "unknown"
        switch status {
        case .notDetermined:        statusString = "notDetermined"
        case .denied:               statusString = "denied"
        case .restricted:           statusString = "restricted"
        case .authorizedWhenInUse:  statusString = "authorizedWhenInUse"
        case .authorizedAlways:     statusString = "authorizedAlways"
        @unknown default:           statusString = "unknown"
        }

        let info: [String: Any] = [
            "status": statusString,
            "locationServicesEnabled": locationServicesEnabled,
            "canRequest": status == .notDetermined
        ]

        let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: info)
        commandDelegate.send(result, callbackId: command.callbackId)
    }

    // MARK: - openLocationSettings

    @objc(openLocationSettings:)
    func openLocationSettings(command: CDVInvokedUrlCommand) {
        // En iOS no se puede abrir directamente Location Services,
        // pero sí los settings generales de la app
        if let settingsUrl = URL(string: UIApplication.openSettingsURLString) {
            DispatchQueue.main.async {
                UIApplication.shared.open(settingsUrl)
            }
        }

        let info: [String: Any] = [
            "opened": true,
            "message": "Se abrió la configuración de la app"
        ]
        let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: info)
        commandDelegate.send(result, callbackId: command.callbackId)
    }

    // MARK: - CLLocationManagerDelegate

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let location = locations.last else { return }
        let positionData = buildPositionData(location)

        if let callbackId = currentPositionCallbackId {
            let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: positionData)
            commandDelegate.send(result, callbackId: callbackId)
            currentPositionCallbackId = nil

            // Si fue one-shot (getCurrentPosition), parar updates si no hay watch activo
            if isOneShot && watchCallbackId == nil {
                locationManager?.stopUpdatingLocation()
            }
            isOneShot = false
        }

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

    func locationManager(_ manager: CLLocationManager, didChangeAuthorization status: CLAuthorizationStatus) {
        // Manejar requestPermission callback
        if pendingAction == "requestPermission", let callbackId = permissionCallbackId {
            var statusString = "unknown"
            switch status {
            case .notDetermined:        statusString = "notDetermined"
            case .denied:               statusString = "denied"
            case .restricted:           statusString = "restricted"
            case .authorizedWhenInUse:  statusString = "authorizedWhenInUse"
            case .authorizedAlways:     statusString = "authorizedAlways"
            @unknown default:           statusString = "unknown"
            }

            let info: [String: Any] = [
                "status": statusString,
                "openedSettings": false,
                "message": status == .authorizedWhenInUse || status == .authorizedAlways
                    ? "Permiso concedido"
                    : "Permiso denegado por el usuario"
            ]
            let result = CDVPluginResult(status: CDVCommandStatus_OK, messageAs: info)
            commandDelegate.send(result, callbackId: callbackId)
            permissionCallbackId = nil
            pendingAction = nil
            return
        }

        // Manejar getCurrentPosition / watchPosition pendientes
        guard status == .authorizedWhenInUse || status == .authorizedAlways else { return }

        if pendingAction == "getCurrentPosition" && currentPositionCallbackId != nil {
            isOneShot = true
            manager.startUpdatingLocation()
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
