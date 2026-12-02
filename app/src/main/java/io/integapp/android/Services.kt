package io.integapp.android

import android.content.Context
import android.content.pm.PackageManager
import com.rosan.dhizuku.api.Dhizuku
import com.rosan.dhizuku.api.DhizukuRequestPermissionListener
import rikka.shizuku.Shizuku

internal enum class Service(val label: String, val packageName: String, val capability: Capability) {
    Shizuku("Shizuku", "moe.shizuku.privileged.api", Capability.Shizuku),
    Dhizuku("Dhizuku", "com.rosan.dhizuku", Capability.Dhizuku)
}

internal enum class ServiceState(@get:androidx.annotation.StringRes val label: Int) {
    Checking(R.string.service_checking), Unavailable(R.string.service_unavailable), PermissionNeeded(R.string.service_permission_needed), Granted(R.string.service_granted)
}

internal object Services {
    fun status(context: Context, service: Service): ServiceState = runCatching {
        val connected = when (service) {
            Service.Shizuku -> Shizuku.pingBinder() && !Shizuku.isPreV11()
            Service.Dhizuku -> Dhizuku.init(context.applicationContext)
        }
        if (!connected) return ServiceState.Unavailable
        val granted = when (service) {
            Service.Shizuku -> Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            Service.Dhizuku -> Dhizuku.isPermissionGranted()
        }
        if (granted) ServiceState.Granted else ServiceState.PermissionNeeded
    }.getOrDefault(ServiceState.Unavailable)

    fun requestShizuku(requestCode: Int) {
        if (!Shizuku.pingBinder() || Shizuku.isPreV11()) throw PackageError(message(R.string.error_shizuku_start))
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return
        if (Shizuku.shouldShowRequestPermissionRationale()) {
            throw PackageError(message(R.string.error_shizuku_allow))
        }
        Shizuku.requestPermission(requestCode)
    }

    fun requestDhizuku(context: Context, callback: (Int) -> Unit) {
        if (!Dhizuku.init(context.applicationContext)) throw PackageError(message(R.string.error_dhizuku_setup))
        if (Dhizuku.isPermissionGranted()) {
            callback(PackageManager.PERMISSION_GRANTED)
            return
        }
        Dhizuku.requestPermission(object : DhizukuRequestPermissionListener() {
            override fun onRequestPermission(grantResult: Int) = callback(grantResult)
        })
    }

    fun read(context: Context, service: Service): String {
        if (status(context, service) != ServiceState.Granted) {
            throw PackageError(message(R.string.error_service_connect, service.label))
        }
        return when (service) {
            Service.Shizuku -> context.getString(R.string.service_shizuku_details, Shizuku.getVersion(), Shizuku.getUid())
            Service.Dhizuku -> context.getString(R.string.service_dhizuku_details, Dhizuku.getVersionCode(), Dhizuku.getOwnerPackageName())
        }
    }
}
