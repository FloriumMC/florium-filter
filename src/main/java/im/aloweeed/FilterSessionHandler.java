package im.aloweeed;

import com.velocitypowered.api.proxy.Player;
import net.elytrium.limboapi.api.Limbo;
import net.elytrium.limboapi.api.LimboSessionHandler;
import net.elytrium.limboapi.api.player.LimboPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.TitlePart;

final class FilterSessionHandler implements LimboSessionHandler {
    private final FloriumFilter plugin;
    private final Player proxy;
    private final Admission.Identity identity;
    private final CoursePool pool;
    private final CoursePool.Course course;
    private final RunState run;
    private LimboPlayer player;
    private boolean grounded, closed;

    FilterSessionHandler(FloriumFilter plugin, Player proxy, Admission.Identity identity,
                         CoursePool pool, CoursePool.Course course) {
        this.plugin = plugin;
        this.proxy = proxy;
        this.identity = identity;
        this.pool = pool;
        this.course = course;
        run = new RunState(pool.settings.LIMITS, pool.settings.VALIDATE.ENABLED, course.blocks(), System.nanoTime());
    }

    @Override
    public synchronized void onSpawn(Limbo server, LimboPlayer player) {
        if (closed) return;
        this.player = player;
        proxy.sendTitlePart(TitlePart.TITLE, pool.title);
        proxy.sendTitlePart(TitlePart.SUBTITLE, pool.subtitle);
        proxy.sendActionBar(pool.attempts[0]);
        player.writePacket(course.chunk());
        player.writePacketAndFlush(pool.teleport);
    }

    // LimboAPI invokes onGround once per packet, then the three-argument
    // onMove even for combined move/rotate packets. Do not count those twice.
    @Override
    public synchronized void onGround(boolean onGround) {
        if (closed || player == null) return;
        grounded = onGround;
        if (!run.allowPacket(System.nanoTime())) kick(pool.invalid);
    }

    @Override
    public synchronized void onMove(double x, double y, double z) {
        if (closed || player == null) return;
        handle(run.move(x, y, z, grounded, System.nanoTime()));
    }

    synchronized void check(long now) {
        if (closed) return;
        if (!proxy.isActive()) onDisconnect();
        else handle(run.expiry(now));
    }

    private void handle(RunState.Result result) {
        switch (result) {
            case CONTINUE -> {}
            case RETRY -> {
                player.writePacketAndFlush(pool.teleport);
                proxy.sendActionBar(pool.attempts[run.attempt]);
            }
            case PASSED -> {
                plugin.remember(identity);
                onDisconnect();
                player.disconnect();
            }
            case INVALID -> kick(pool.invalid);
            case FAILED -> kick(pool.failed);
            case TIMEOUT -> kick(pool.timeout);
            case IDLE -> kick(pool.idle);
        }
    }

    private void kick(Component reason) {
        onDisconnect();
        proxy.disconnect(reason);
    }

    @Override
    public synchronized void onDisconnect() {
        if (closed) return;
        closed = true;
        plugin.sessions.remove(proxy, this);
        plugin.admission.release(identity.address());
        pool.release();
    }
}
