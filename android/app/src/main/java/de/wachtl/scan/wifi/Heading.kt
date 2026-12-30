package de.wachtl.scan.wifi

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Die Blickrichtung des Handys in Grad, 0 ist Norden.
 *
 * Grundlage ist der Drehvektor, in den Android Kreisel, Beschleunigung und Magnetfeld
 * zusammenrechnet. Neben Stahlträgern, Kabeltrassen und Serverschränken ist der
 * magnetische Nordwert unzuverlässig – für eine Drehung auf der Stelle, bei der nur
 * die Winkel *zueinander* zählen, trägt der Kreisel das Ergebnis trotzdem.
 */
object Heading {

    fun available(context: Context): Boolean {
        val manager = context.getSystemService(SensorManager::class.java) ?: return false
        return manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null ||
            manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null
    }

    fun flow(context: Context): Flow<Float> = callbackFlow {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: manager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        if (manager == null || sensor == null) {
            close()
            return@callbackFlow
        }
        val rotation = FloatArray(9)
        val orientation = FloatArray(3)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotation, event.values)
                SensorManager.getOrientation(rotation, orientation)
                val degrees = Math.toDegrees(orientation[0].toDouble()).toFloat()
                trySend((degrees + 360f) % 360f)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        awaitClose { manager.unregisterListener(listener) }
    }
}
