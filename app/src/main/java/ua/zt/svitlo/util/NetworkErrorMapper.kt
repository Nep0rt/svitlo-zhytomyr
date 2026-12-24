package ua.zt.svitlo.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import ua.zt.svitlo.data.model.NetworkErrorKind
import ua.zt.svitlo.data.model.UiError
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Перевіряє наявність інтернету та перетворює технічні винятки
 * на зрозумілі для користувача повідомлення українською.
 */
object NetworkErrorMapper {

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
    }

    fun mapScheduleError(context: Context, error: Throwable?, hasCachedData: Boolean): UiError {
        val offline = !isOnline(context) || isOfflineException(error)
        if (offline) {
            return UiError(
                kind = NetworkErrorKind.OFFLINE,
                title = "Немає підключення до інтернету",
                subtitle = if (hasCachedData) {
                    "Показано останній збережений графік"
                } else {
                    "Перевірте Wi-Fi або мобільний інтернет і спробуйте ще раз"
                }
            )
        }

        val msg = error?.message.orEmpty()
        if (msg.contains("верстка", ignoreCase = true) || msg.contains("таблицю", ignoreCase = true)) {
            return UiError(
                kind = NetworkErrorKind.PARSE_ERROR,
                title = "Не вдалося прочитати графік",
                subtitle = "Можливо, на сайті Житомиробленерго оновлюють сторінку"
            )
        }

        return UiError(
            kind = NetworkErrorKind.SERVER_UNAVAILABLE,
            title = "Сервер тимчасово не відповідає",
            subtitle = if (hasCachedData) {
                "Показано збережені дані. Спробуйте оновити трохи пізніше"
            } else {
                "Не вдалося завантажити графік. Спробуйте за хвилину"
            }
        )
    }

    fun mapSimpleError(context: Context, error: Throwable?): String {
        if (!isOnline(context) || isOfflineException(error)) {
            return "Немає підключення до інтернету"
        }
        return "Сервіс тимчасово не відповідає. Спробуйте трохи пізніше"
    }

    private fun isOfflineException(error: Throwable?): Boolean {
        if (error == null) return false
        var current: Throwable? = error
        while (current != null) {
            if (current is UnknownHostException || current is NoRouteToHostException) {
                return true
            }
            val msg = current.message.orEmpty()
            if (msg.contains("Unable to resolve host", ignoreCase = true) ||
                msg.contains("No address associated with hostname", ignoreCase = true) ||
                msg.contains("Network is unreachable", ignoreCase = true)
            ) {
                return true
            }
            current = current.cause
        }
        return error is ConnectException || (error is IOException && error !is SocketTimeoutException && error.message?.contains("Failed to connect", true) == true)
    }
}
