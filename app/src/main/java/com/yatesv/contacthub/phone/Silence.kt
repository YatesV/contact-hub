package com.yatesv.contacthub.phone

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.CallLog
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager
import com.yatesv.contacthub.Hub
import com.yatesv.contacthub.data.CallEntry
import com.yatesv.contacthub.data.HubLog
import com.yatesv.contacthub.data.Phone
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Who gets silenced by "Silence unknown callers". */
object UnknownCaller {
    /**
     * Rings when: they're a contact, you've called or talked to them before, you've texted them, they call twice within
     * 15 minutes, or you called an emergency number in the last day (they may be calling back from any number).
     */
    fun silence(number: String, inContacts: Boolean, texted: Boolean, calls: List<CallEntry>, isEmergency: (String) -> Boolean, now: Long = System.currentTimeMillis()): Boolean {
        if (inContacts || texted) return false
        val n = Phone.norm(number)
        if (calls.any { it.type == CallLog.Calls.OUTGOING_TYPE && now - it.date < 86_400_000L && isEmergency(it.number) }) return false
        if (n.isBlank()) return true
        val theirs = calls.filter { Phone.norm(it.number) == n }
        return theirs.none { it.type == CallLog.Calls.OUTGOING_TYPE || (it.type == CallLog.Calls.INCOMING_TYPE && it.duration > 0) || now - it.date < 15 * 60_000L }
    }

    /** Numbers silenced a moment ago, so the call screen stays out of the way too. */
    private val recent = java.util.concurrent.ConcurrentHashMap<String, Long>()
    fun mark(number: String) { recent[Phone.norm(number)] = System.currentTimeMillis() }
    fun wasSilenced(number: String) = recent[Phone.norm(number)]?.let { System.currentTimeMillis() - it < 120_000 } == true
}

/** Android asks this about each incoming call before it rings (while Orbit is the phone app). Never rejects a call; at most it keeps it quiet. */
class CallScreening : CallScreeningService() {
    override fun onScreenCall(d: Call.Details) {
        fun answer(silent: Boolean) = runCatching { respondToCall(d, CallResponse.Builder().setSilenceCall(silent).build()) }.onFailure { HubLog.w("Screening", "couldn't answer", it) }
        if (d.callDirection != Call.Details.DIRECTION_INCOMING || !Hub.settings.value.silenceUnknown) { answer(false); return }
        val number = d.handle?.schemeSpecificPart.orEmpty()
        Hub.scope.launch {
            // If anything is slow or goes wrong, it rings
            val silent = withTimeoutOrNull(3000) { runCatching {
                if (!Hub.contacts.ready) Hub.contacts.all()
                val tm = getSystemService(android.telephony.TelephonyManager::class.java)
                val thread = if (number.isBlank()) 0L else Hub.sms.threadIdFor(Phone.convKey(listOf(number)))
                UnknownCaller.silence(number, Hub.contacts.cached(number) != null, thread > 0 && Hub.sms.history(thread).any { it.second }, Hub.contacts.calls(), { n -> runCatching { tm.isEmergencyNumber(n) }.getOrDefault(false) })
            }.getOrElse { HubLog.w("Screening", "check failed", it); false } } ?: false
            if (silent) UnknownCaller.mark(number)
            answer(silent)
        }
    }
}

/** Turn the ringing phone face down to silence it. Only listens while it's ringing. */
object FlipToSilence {
    /** Face up (or standing) first, then face down for a moment. A phone already lying face down keeps ringing. */
    class Detector { private var wasUp = false; private var downSince = 0L
        fun feed(z: Float, timeMs: Long): Boolean {
            if (z > -3f) { wasUp = true; downSince = 0; return false }
            if (!wasUp || z > -8f) { downSince = 0; return false }
            if (downSince == 0L) downSince = timeMs
            return timeMs - downSince >= 300
        }
    }

    private var listener: SensorEventListener? = null

    fun start(ctx: Context) {
        if (listener != null || !Hub.settings.value.flipToSilence) return
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val d = Detector()
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { if (d.feed(e.values[2], e.timestamp / 1_000_000)) { stop(ctx); runCatching { ctx.getSystemService(TelecomManager::class.java).silenceRinger() }.onFailure { HubLog.w("Flip", "couldn't silence", it) } } }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)) listener = l
    }

    fun stop(ctx: Context) { listener?.let { runCatching { ctx.getSystemService(SensorManager::class.java).unregisterListener(it) } }; listener = null }
}
