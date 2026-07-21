package com.mikemoffit.ncnav.car

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

class NcNavCarAppService : CarAppService() {

    // Concept app intended for sideloading in developer mode; accept any host.
    // Lock this down to the official host allowlist before any real release.
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = NcNavSession()
}

class NcNavSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = NavScreen(carContext)
}
