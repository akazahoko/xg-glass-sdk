package com.xgglass.core.android

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidMotionMonitorTest {
    private var fakeNowMs = 0L

    @Before
    fun setUp() {
        fakeNowMs = 0L
        AndroidMotionMonitor.stop()
        clearSensorManager()
        AndroidMotionMonitor.clockMs = { fakeNowMs }
    }

    @After
    fun tearDown() {
        AndroidMotionMonitor.stop()
        clearSensorManager()
        AndroidMotionMonitor.clockMs = { SystemClock.elapsedRealtime() }
    }

    private fun clearSensorManager() {
        val appContext = mockk<Context>()
        val context = mockk<Context>()
        every { context.applicationContext } returns appContext
        every { appContext.getSystemService(Context.SENSOR_SERVICE) } returns null
        AndroidMotionMonitor.init(context)
    }

    private fun initWithSensorManager(sensorManager: SensorManager) {
        val appContext = mockk<Context>()
        val context = mockk<Context>()
        every { context.applicationContext } returns appContext
        every { appContext.getSystemService(Context.SENSOR_SERVICE) } returns sensorManager
        AndroidMotionMonitor.init(context)
    }

    @Test
    fun `uninitialized and unstarted monitor reports not stationary`() {
        assertFalse(AndroidMotionMonitor.isStationary())
        AndroidMotionMonitor.onAcceleration(0f, 0f, 9.81f)
        fakeNowMs = 10_000L
        assertFalse(AndroidMotionMonitor.isStationary())
    }

    @Test
    fun `start registers accelerometer once and deduplicates repeated calls`() {
        val sensorManager = mockk<SensorManager>()
        val accelerometer = mockk<Sensor>()
        every { sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) } returns accelerometer
        every {
            sensorManager.registerListener(any<SensorEventListener>(), accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
        } returns true

        initWithSensorManager(sensorManager)
        AndroidMotionMonitor.start()
        AndroidMotionMonitor.start()

        verify(exactly = 1) {
            sensorManager.registerListener(any<SensorEventListener>(), accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    @Test
    fun `start fails safely when accelerometer is missing`() {
        val sensorManager = mockk<SensorManager>()
        every { sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) } returns null

        initWithSensorManager(sensorManager)
        AndroidMotionMonitor.start()

        verify(exactly = 0) {
            sensorManager.registerListener(any<SensorEventListener>(), any(), any())
        }
        assertFalse(AndroidMotionMonitor.isStationary())
    }

    @Test
    fun `stop unregisters listener and resets stationary state`() {
        val sensorManager = mockk<SensorManager>()
        val accelerometer = mockk<Sensor>()
        val listenerSlot = slot<SensorEventListener>()
        every { sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) } returns accelerometer
        every {
            sensorManager.registerListener(capture(listenerSlot), accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
        } returns true
        every { sensorManager.unregisterListener(any<SensorEventListener>()) } returns Unit

        initWithSensorManager(sensorManager)
        AndroidMotionMonitor.start()

        fakeNowMs = 1_000L
        AndroidMotionMonitor.onAcceleration(0f, 0f, 9.81f)
        fakeNowMs = 6_000L
        assertTrue(AndroidMotionMonitor.isStationary())

        AndroidMotionMonitor.stop()

        verify(exactly = 1) { sensorManager.unregisterListener(listenerSlot.captured) }
        assertFalse(AndroidMotionMonitor.isStationary())

        // Re-starting must require a fresh stillness window.
        AndroidMotionMonitor.start()
        fakeNowMs = 20_000L
        assertFalse(AndroidMotionMonitor.isStationary())
    }

    @Test
    fun `steady and moving readings transition stationary state using clockMs`() {
        val sensorManager = mockk<SensorManager>()
        val accelerometer = mockk<Sensor>()
        every { sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) } returns accelerometer
        every {
            sensorManager.registerListener(any<SensorEventListener>(), accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
        } returns true

        initWithSensorManager(sensorManager)
        AndroidMotionMonitor.start()

        // Initial gravity sample starts the stillness timer.
        fakeNowMs = 1_000L
        AndroidMotionMonitor.onAcceleration(0f, 0f, 9.81f)
        fakeNowMs = 5_999L
        assertFalse(AndroidMotionMonitor.isStationary())

        // After 5 seconds without significant motion delta, device is stationary.
        fakeNowMs = 6_000L
        assertTrue(AndroidMotionMonitor.isStationary())

        // Significant acceleration spike resets stillness.
        fakeNowMs = 7_000L
        AndroidMotionMonitor.onAcceleration(0f, 0f, 12.0f)
        assertFalse(AndroidMotionMonitor.isStationary())

        // Still not stationary just before the new 5-second window elapses.
        fakeNowMs = 11_999L
        assertFalse(AndroidMotionMonitor.isStationary())

        // Stationary again after 5 full seconds from the last motion event.
        fakeNowMs = 12_000L
        assertTrue(AndroidMotionMonitor.isStationary())
    }
}
