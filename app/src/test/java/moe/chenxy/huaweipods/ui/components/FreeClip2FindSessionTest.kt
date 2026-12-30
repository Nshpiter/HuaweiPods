package moe.chenxy.huaweipods.ui.components

import moe.chenxy.huaweipods.pods.FreeClip2Earbud
import moe.chenxy.huaweipods.pods.FreeClip2Earbud.LEFT
import moe.chenxy.huaweipods.pods.FreeClip2Earbud.RIGHT
import moe.chenxy.huaweipods.pods.FreeClip2FindState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FreeClip2FindSessionTest {
    private val commands = mutableListOf<String>()
    private val errors = mutableListOf<FreeClip2FindError>()
    private val reads = ArrayDeque<(FreeClip2FindState?) -> Unit>()
    private val starts = ArrayDeque<(Boolean) -> Unit>()
    private val stops = ArrayDeque<(Boolean) -> Unit>()
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private val session = FreeClip2FindSession(
        transport = object : FreeClip2FindTransport {
            override fun read(ringing: Boolean, onState: (FreeClip2FindState?) -> Unit) {
                reads.addLast(onState)
            }

            override fun start(earbud: FreeClip2Earbud, onConfirmed: (Boolean) -> Unit) {
                commands += "start $earbud"
                starts.addLast(onConfirmed)
            }

            override fun stop(earbud: FreeClip2Earbud, onConfirmed: (Boolean) -> Unit) {
                commands += "stop $earbud"
                stops.addLast(onConfirmed)
            }
        },
        schedule = { delay, action -> timers += delay to action },
        onError = { errors += it },
    )

    private fun state(ringing: Boolean? = false, worn: Boolean? = false, otherWorn: Boolean = false) = FreeClip2FindState(
        ringing = ringing?.let { mapOf(LEFT to it, RIGHT to false) }.orEmpty(),
        worn = worn?.let { mapOf(LEFT to it, RIGHT to otherWorn) }.orEmpty(),
    )

    private fun fire(delay: Long) {
        val timer = timers.first { it.first == delay }
        timers -= timer
        timer.second()
    }

    private fun ringLeft() {
        session.start(LEFT)
        reads.removeFirst()(state())
        starts.removeFirst()(true)
        assertEquals(FreeClip2FindPhase.RINGING, session.phase)
    }

    @Test
    fun `never rings unless the target is reported silent-capable and off the ear`() {
        listOf(
            null to FreeClip2FindError.NO_RESPONSE,
            state(ringing = null) to FreeClip2FindError.UNSUPPORTED,
            state(worn = null) to FreeClip2FindError.WEAR_UNKNOWN,
            state(worn = true) to FreeClip2FindError.WORN,
        ).forEach { (reply, error) ->
            session.start(LEFT)
            reads.removeFirst()(reply)
            assertEquals(error, errors.removeLast())
            assertEquals(FreeClip2FindPhase.IDLE, session.phase)
        }
        assertEquals(emptyList<String>(), commands)
    }

    @Test
    fun `a lost earbud can ring while the other one is worn`() {
        session.start(LEFT)
        reads.removeFirst()(state(otherWorn = true))
        assertEquals(listOf("start LEFT"), commands)
    }

    @Test
    fun `leaving during the check sends nothing`() {
        session.start(LEFT)
        session.stop()
        reads.removeFirst()(state())
        assertEquals(emptyList<String>(), commands)
        assertEquals(FreeClip2FindPhase.IDLE, session.phase)
    }

    @Test
    fun `leaving before the start reply still stops`() {
        session.start(LEFT)
        reads.removeFirst()(state())
        session.stop()
        starts.removeFirst()(true)
        assertEquals(listOf("start LEFT", "stop LEFT"), commands)
        stops.removeFirst()(true)
        assertNull(session.earbud)
    }

    @Test
    fun `unconfirmed start is stopped in case the earbud is already ringing`() {
        session.start(LEFT)
        reads.removeFirst()(state())
        starts.removeFirst()(false)
        assertEquals(listOf("start LEFT", "stop LEFT"), commands)
        assertEquals(listOf(FreeClip2FindError.START_UNCONFIRMED), errors)
    }

    @Test
    fun `stops after one minute`() {
        ringLeft()
        fire(FreeClip2FindSession.RING_LIMIT_MS)
        assertEquals(listOf("start LEFT", "stop LEFT"), commands)
    }

    @Test
    fun `stops as soon as polling reports the earbud is worn`() {
        ringLeft()
        fire(FreeClip2FindSession.POLL_INTERVAL_MS)
        reads.removeFirst()(state(ringing = true))
        assertEquals(FreeClip2FindPhase.RINGING, session.phase)
        fire(FreeClip2FindSession.POLL_INTERVAL_MS)
        reads.removeFirst()(state(ringing = true, worn = true))
        assertEquals(listOf("start LEFT", "stop LEFT"), commands)
        assertEquals(listOf(FreeClip2FindError.WORN), errors)
    }

    @Test
    fun `a missed poll keeps polling`() {
        ringLeft()
        fire(FreeClip2FindSession.POLL_INTERVAL_MS)
        reads.removeFirst()(null)
        assertEquals(FreeClip2FindPhase.RINGING, session.phase)
        assertEquals(1, timers.count { it.first == FreeClip2FindSession.POLL_INTERVAL_MS })
    }

    @Test
    fun `unconfirmed stop stays visible and can be retried`() {
        ringLeft()
        session.stop()
        stops.removeFirst()(false)
        assertEquals(FreeClip2FindPhase.STOP_FAILED, session.phase)
        assertEquals(LEFT, session.earbud)
        session.stop()
        stops.removeFirst()(true)
        assertEquals(FreeClip2FindPhase.IDLE, session.phase)
        assertEquals(listOf("start LEFT", "stop LEFT", "stop LEFT"), commands)
    }

    @Test
    fun `old timers cannot stop a later ring`() {
        ringLeft()
        val oldLimit = timers.first { it.first == FreeClip2FindSession.RING_LIMIT_MS }
        session.stop()
        stops.removeFirst()(true)
        ringLeft()
        oldLimit.second()
        assertEquals(FreeClip2FindPhase.RINGING, session.phase)
    }
}
