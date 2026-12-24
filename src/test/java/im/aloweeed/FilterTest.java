package im.aloweeed;

import java.net.InetAddress;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.UUID;
import org.junit.Test;

import static im.aloweeed.RunState.Result.*;
import static org.junit.Assert.*;

public class FilterTest {
    private static final long SECOND = 1_000_000_000L;
    private static final CoursePool.Block[] PATH = {
            new CoursePool.Block(8, 66, 0), new CoursePool.Block(8, 66, 3), new CoursePool.Block(8, 66, 6)
    };
    private final Settings.LIMITS limits = new Settings.LIMITS();
    private final RunState run = new RunState(limits, true, PATH, 0);
    private final Admission gate = new Admission();

    @Test
    public void rejectMalformedLimitsBeforeRewrite() throws Exception {
        var file = Files.createTempFile("floriumfilter-", ".yml");
        try {
            for (String value : new String[]{"nope", "2.5", "null", "2147483648"}) {
                String input = "limits:\n  attempts: " + value + "\n";
                Files.writeString(file, input);
                assertThrows(IllegalArgumentException.class, () -> Settings.validateFile(file));
                assertEquals(input, Files.readString(file));
            }
            Files.writeString(file, "limits:\n  attempts: 4\n");
            Settings.validateFile(file);
            Files.writeString(file, "prefix: legacy\n");
            Settings.validateFile(file);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    public void idleAndDeadline() {
        assertEquals(CONTINUE, run.move(8.51, 67, 0.5, true, 29 * SECOND));
        assertEquals(IDLE, run.move(8.6, 67, 0.5, true, 30 * SECOND));
        for (long i = 20; i < 120; i += 20) {
            assertEquals(CONTINUE, run.move(8.5 + i / 200.0, 67, 0.5, true, i * SECOND));
        }
        assertEquals(TIMEOUT, run.expiry(120 * SECOND));
    }

    @Test
    public void attemptsAndStalePackets() {
        for (int attempt = 1; attempt < 3; attempt++) {
            assertEquals(RETRY, run.move(8, 49, 1, false, SECOND));
            assertEquals(CONTINUE, run.move(8, 48, 1, false, SECOND));
            assertEquals(attempt, run.attempt);
            assertEquals(CONTINUE, run.move(8.5, 67, 0.5, true, SECOND));
        }
        assertEquals(FAILED, run.move(8, 49, 1, false, SECOND));
    }

    @Test
    public void requireLandings() {
        for (int i = 1; i <= 6; i++) {
            assertEquals(i == 6 ? PASSED : CONTINUE, run.move(8.5, 67, i + 0.5, i % 3 == 0, i * SECOND));
        }
    }

    @Test
    public void skipAndFlood() {
        assertEquals(INVALID, run.move(Double.NaN, 67, 0, true, 0));
        assertEquals(INVALID, run.move(8, 67, 3, true, 0));
        for (int i = 1; i <= 6; i++) {
            assertEquals(i == 6 ? INVALID : CONTINUE, run.move(8.5, 67, i + 0.5, i == 6, i * SECOND));
        }
        for (int i = 0; i < 120; i++) assertTrue(run.allowPacket(0));
        assertFalse(run.allowPacket(0));
        assertTrue(run.allowPacket(SECOND));
    }

    private static InetAddress ip(int i) throws Exception {
        return InetAddress.getByAddress(new byte[]{10, 0, (byte)(i >> 8), (byte)i});
    }

    @Test
    public void cacheBoundToAddressAndTime() throws Exception {
        var id = new Admission.Identity(new UUID(0, 1), ip(1));
        var other = new Admission.Identity(id.uuid(), ip(2));
        limits.VERIFIED_CAPACITY = 1;
        gate.remember(id, limits, 0);
        assertTrue(gate.passed(id, limits, SECOND));
        assertFalse(gate.passed(other, limits, SECOND));
        gate.remember(other, limits, SECOND);
        assertFalse(gate.passed(id, limits, SECOND));
        assertFalse(gate.passed(other, limits, 3601 * SECOND));
    }

    @Test
    public void admissionLimits() throws Exception {
        limits.MAX_ACTIVE = 5;
        limits.STARTS_PER_SECOND = 4;
        for (int i = 0; i < 3; i++) assertTrue(gate.acquire(ip(1), limits, 0));
        assertFalse(gate.acquire(ip(1), limits, 0));
        assertTrue(gate.acquire(ip(2), limits, 0));
        assertFalse(gate.acquire(ip(3), limits, 0));
        assertTrue(gate.acquire(ip(1), limits, SECOND));
        assertFalse(gate.acquire(ip(3), limits, SECOND));
        gate.release(ip(2));
        assertFalse(gate.acquire(ip(1), limits, SECOND));
        assertTrue(gate.acquire(ip(3), limits, SECOND));
    }

    @Test
    public void simulateOneHundredStartsPerSecond() throws Exception {
        record Session(InetAddress ip, RunState state) {}
        var active = new ArrayDeque<Session>();
        int started = 0, expired = 0, peak = 0;
        for (int tick = 0; tick < 90 * 20; tick++) {
            long now = tick * SECOND / 20;
            while (!active.isEmpty() && active.getFirst().state.expiry(now) == IDLE) {
                gate.release(active.removeFirst().ip);
                expired++;
            }
            if (tick < 60 * 20) {
                for (int i = 0; i < 5; i++) {
                    var ip = ip(started++);
                    assertTrue(gate.acquire(ip, limits, now));
                    active.addLast(new Session(ip, new RunState(limits, true, PATH, now)));
                }
            }
            peak = Math.max(peak, active.size());
            for (var session : active) {
                assertTrue(session.state.allowPacket(now));
                assertEquals(CONTINUE, session.state.move(8.5, 67, 0.5, true, now));
            }
        }
        assertEquals(6000, expired);
        assertEquals(3000, peak);
        assertTrue(active.isEmpty());
    }
}
