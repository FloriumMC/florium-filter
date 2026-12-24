package im.aloweeed;

import java.net.InetAddress;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

final class Admission {
    record Identity(UUID uuid, InetAddress address) {}

    private final Map<InetAddress, Integer> active = new HashMap<>();
    private final Map<InetAddress, Integer> starts = new HashMap<>();
    private final LinkedHashMap<Identity, Long> verified = new LinkedHashMap<>();
    private int online, count;
    private long window;

    synchronized boolean acquire(InetAddress ip, Settings.LIMITS limits, long now) {
        if (now - window >= 1_000_000_000L || count == 0) {
            window = now;
            count = 0;
            starts.clear();
        }
        if (online >= limits.MAX_ACTIVE || count >= limits.STARTS_PER_SECOND) return false;
        int concurrent = active.getOrDefault(ip, 0);
        int recent = starts.getOrDefault(ip, 0);
        if (concurrent >= limits.MAX_ACTIVE_PER_IP || recent >= limits.STARTS_PER_IP_PER_SECOND) return false;
        active.put(ip, concurrent + 1);
        starts.put(ip, recent + 1);
        online++;
        count++;
        return true;
    }

    synchronized void release(InetAddress ip) {
        active.compute(ip, (key, n) -> n == 1 ? null : n - 1);
        online--;
    }

    synchronized boolean passed(Identity id, Settings.LIMITS limits, long now) {
        Long time = verified.get(id);
        if (time == null) return false;
        if (now - time < TimeUnit.MINUTES.toNanos(limits.VERIFIED_MINUTES)) return true;
        verified.remove(id);
        return false;
    }

    synchronized void remember(Identity id, Settings.LIMITS limits, long now) {
        if (limits.VERIFIED_MINUTES == 0) return;
        verified.putLast(id, now);
        while (verified.size() > limits.VERIFIED_CAPACITY) verified.pollFirstEntry();
    }

    synchronized void forget(Identity id) {
        verified.remove(id);
    }

    synchronized void clearVerified() {
        verified.clear();
    }
}
