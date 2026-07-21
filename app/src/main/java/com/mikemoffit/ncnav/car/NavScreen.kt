package com.mikemoffit.ncnav.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Distance
import androidx.car.app.model.Template
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.util.TimeZone

/**
 * The single car screen: a NavigationTemplate over the custom map surface.
 *
 * The host draws the maneuver card, travel estimate and action strip from the
 * data below; everything on the map layer itself comes from [MapRenderer].
 */
class NavScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {

    private val sim = NavSimulator(onNavDataChanged = {
        updateTrip()
        invalidate()
    })
    private val renderer = MapRenderer(carContext, sim)
    private val navigationManager =
        carContext.getCarService(NavigationManager::class.java)

    private val backgroundColor =
        CarColor.createCustom(0xFF050709.toInt(), 0xFF050709.toInt())

    init {
        lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        renderer.attach()
        navigationManager.setNavigationManagerCallback(object : NavigationManagerCallback {
            override fun onStopNavigation() {
                sim.stop()
                invalidate()
            }
        })
        navigationManager.navigationStarted()
        sim.start()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        sim.stop()
        navigationManager.navigationEnded()
        renderer.detach()
    }

    override fun onGetTemplate(): Template {
        val turn = sim.currentTurn()

        val step = Step.Builder(turn.cue)
            .setRoad(turn.road)
            .setManeuver(Maneuver.Builder(turn.maneuverType).build())
            .build()

        val routingInfo = RoutingInfo.Builder()
            .setCurrentStep(step, maneuverDistance())
            .build()

        val travelEstimate = TravelEstimate.Builder(
            Distance.create(sim.remainingMeters() / 1000.0, Distance.UNIT_KILOMETERS),
            DateTimeWithZone.create(sim.arrivalTimeMillis(), TimeZone.getDefault()),
        )
            .setRemainingTimeSeconds(sim.remainingTimeSeconds())
            .setRemainingTimeColor(CarColor.YELLOW)
            .setRemainingDistanceColor(CarColor.YELLOW)
            .build()

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Re-center")
                    .setOnClickListener { renderer.resetCamera() }
                    .build(),
            )
            .addAction(
                Action.Builder()
                    .setTitle("Exit")
                    .setOnClickListener { carContext.finishCarApp() }
                    .build(),
            )
            .build()

        return NavigationTemplate.Builder()
            .setNavigationInfo(routingInfo)
            .setDestinationTravelEstimate(travelEstimate)
            .setActionStrip(actionStrip)
            .setBackgroundColor(backgroundColor)
            .build()
    }

    private fun maneuverDistance(): Distance {
        val meters = sim.distanceToManeuverMeters()
        return if (meters < 1000f) {
            // Rounded to 25 m so the card doesn't flicker through every value.
            Distance.create((meters / 25f).toInt() * 25.0, Distance.UNIT_METERS)
        } else {
            Distance.create(meters / 1000.0, Distance.UNIT_KILOMETERS)
        }
    }

    private fun updateTrip() {
        val turn = sim.currentTurn()
        val step = Step.Builder(turn.cue)
            .setRoad(turn.road)
            .setManeuver(Maneuver.Builder(turn.maneuverType).build())
            .build()
        val stepEstimate = TravelEstimate.Builder(
            Distance.create(sim.distanceToManeuverMeters().toDouble(), Distance.UNIT_METERS),
            DateTimeWithZone.create(sim.arrivalTimeMillis(), TimeZone.getDefault()),
        ).build()
        val destination = Destination.Builder()
            .setName(NavSimulator.DESTINATION_NAME)
            .setAddress(NavSimulator.DESTINATION_ADDRESS)
            .build()
        val destinationEstimate = TravelEstimate.Builder(
            Distance.create(sim.remainingMeters() / 1000.0, Distance.UNIT_KILOMETERS),
            DateTimeWithZone.create(sim.arrivalTimeMillis(), TimeZone.getDefault()),
        )
            .setRemainingTimeSeconds(sim.remainingTimeSeconds())
            .build()

        navigationManager.updateTrip(
            Trip.Builder()
                .addStep(step, stepEstimate)
                .addDestination(destination, destinationEstimate)
                .setCurrentRoad(turn.road)
                .build(),
        )
    }
}
