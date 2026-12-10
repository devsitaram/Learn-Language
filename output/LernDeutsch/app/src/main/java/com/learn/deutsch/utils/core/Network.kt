package com.learn.deutsch.utils.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** True when the default network can reach the internet (no network, or airplane mode, = false). */
fun Context.hasInternet(): Boolean {
    val cm = getSystemService(ConnectivityManager::class.java) ?: return true
    return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}
