package de.kwesto

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Android 17 guards the local network: an app may only reach addresses at home (192.168.…, a
 * home server's name from the router's DNS) with the runtime permission ACCESS_LOCAL_NETWORK.
 * Browsers have it, so a home server works there but not in the app until the player allows it.
 */
object LocalNetwork {
    const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    private const val FIRST_SDK = 37   // Android 17

    /** Does this phone want the permission, and is it still missing? */
    fun missing(context: Context): Boolean =
        Build.VERSION.SDK_INT >= FIRST_SDK &&
            context.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED
}
