package im.aloweeed;

import java.util.concurrent.TimeUnit;

final class RunState {
    enum Result { CONTINUE, RETRY, PASSED, FAILED, INVALID, IDLE, TIMEOUT }

    private final Settings.LIMITS limits;
    private final boolean validate;
    private final CoursePool.Block[] path;
    private final long started;
    private long lastMove, window;
    private int packets, next = 1; // Spawn is already on the first block.
    private double x = 8.5, y = 67, z = 0.5;
    private boolean returning;
    int attempt;

    RunState(Settings.LIMITS limits, boolean validate, CoursePool.Block[] path, long now) {
        this.limits = limits;
        this.validate = validate;
        this.path = path;
        started = lastMove = window = now;
    }

    Result expiry(long now) {
        if (now - started >= TimeUnit.SECONDS.toNanos(limits.TIMEOUT_SECONDS)) return Result.TIMEOUT;
        if (now - lastMove >= TimeUnit.SECONDS.toNanos(limits.IDLE_SECONDS)) return Result.IDLE;
        return Result.CONTINUE;
    }

    boolean allowPacket(long now) {
        if (now - window >= 1_000_000_000L) {
            window = now;
            packets = 0;
        }
        return ++packets <= limits.MOVEMENT_PACKETS_PER_SECOND;
    }

    Result move(double px, double py, double pz, boolean grounded, long now) {
        Result expired = expiry(now);
        if (expired != Result.CONTINUE) return expired;
        if (!Double.isFinite(px) || !Double.isFinite(py) || !Double.isFinite(pz)
                || Math.abs(px) > 64 || Math.abs(pz) > 64 || Math.abs(py) > 128) return Result.INVALID;

        // Ignore in-flight fall packets until the client is back at spawn.
        if (returning) {
            if (Math.abs(px - x) > 1 || Math.abs(py - y) > 1 || Math.abs(pz - z) > 1) return Result.CONTINUE;
            returning = false;
        }
        if (py < 50) {
            if (++attempt >= limits.ATTEMPTS) return Result.FAILED;
            next = 1;
            returning = true;
            x = 8.5;
            y = 67;
            z = 0.5;
            return Result.RETRY;
        }
        double dx = px - x, dy = py - y, dz = pz - z;
        if (validate && (dx * dx + dz * dz > 2.25 || dy > 1.5)) return Result.INVALID;
        if (dx * dx + dy * dy + dz * dz >= 0.0025) {
            x = px;
            y = py;
            z = pz;
            lastMove = now;
        }
        if (!grounded) return Result.CONTINUE;
        if (path[next].standing(px, py, pz)) {
            if (++next == path.length) return Result.PASSED;
        } else if (validate && path[path.length - 1].standing(px, py, pz)) {
            return Result.INVALID;
        }
        return Result.CONTINUE;
    }
}
