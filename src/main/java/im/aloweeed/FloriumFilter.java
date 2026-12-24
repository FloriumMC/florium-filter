package im.aloweeed;

import com.google.inject.Inject;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.PluginContainer;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import net.elytrium.limboapi.api.LimboFactory;
import net.elytrium.limboapi.api.event.LoginLimboRegisterEvent;
import net.elytrium.limboapi.thirdparty.commons.config.YamlConfig;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

@Plugin(id = "floriumfilter", name = "FloriumFilter", version = "1.0", authors = "aloweeed",
        dependencies = @Dependency(id = "limboapi"))
public class FloriumFilter {
    final Admission admission = new Admission();
    final ConcurrentHashMap<Player, FilterSessionHandler> sessions = new ConcurrentHashMap<>();
    private final ProxyServer server;
    private final Logger logger;
    private final Path configFile;
    private LimboFactory factory;
    private volatile CoursePool current;
    private ScheduledTask timer;

    @Inject
    public FloriumFilter(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
        this.logger = logger;
        this.server = server;
        configFile = dataDirectory.resolve("config.yml");
    }

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        factory = (LimboFactory) server.getPluginManager().getPlugin("limboapi")
                .flatMap(PluginContainer::getInstance)
                .orElseThrow(() -> new IllegalStateException("LimboAPI instance is not available"));
        reload();
        timer = server.getScheduler().buildTask(this, () -> {
            long now = System.nanoTime();
            sessions.values().forEach(session -> session.check(now));
        }).repeat(Duration.ofMillis(500)).schedule();

        server.getCommandManager().register("floriumfilterreload", (SimpleCommand) invocation -> {
            var source = invocation.source();
            if (source instanceof Player && !source.hasPermission("floriumfilter.reload")) return;
            try {
                source.sendMessage(reload());
            } catch (RuntimeException failure) {
                logger.error("Cannot reload FloriumFilter", failure);
                source.sendMessage(Component.text("Ошибка загрузки config.yml. Проверьте консоль."));
            }
        });
        server.getCommandManager().register("sendfilter", (SimpleCommand) invocation -> {
            var source = invocation.source();
            if (source instanceof Player && !source.hasPermission("floriumfilter.send")) return;
            if (invocation.arguments().length != 1) return;
            Player player = server.getPlayer(invocation.arguments()[0]).orElse(null);
            CoursePool pool = current;
            var strings = pool.settings.STRINGS;
            if (player == null) {
                source.sendMessage(pool.serializer.deserialize(strings.NOT_FOUND));
            } else if (start(player, identity(player))) {
                source.sendMessage(pool.serializer.deserialize(strings.SENT_FILTER.formatted(player.getUsername())));
            } else {
                source.sendMessage(pool.busy);
            }
        });
    }

    private static Admission.Identity identity(Player player) {
        return new Admission.Identity(player.getUniqueId(), player.getRemoteAddress().getAddress());
    }

    @Subscribe(priority = 1)
    public void onLogin(LoginLimboRegisterEvent event) {
        Player player = event.getPlayer();
        var id = identity(player);
        CoursePool pool = current;
        if (pool == null) {
            player.disconnect(Component.text("Фильтр недоступен"));
        } else if (!admission.passed(id, pool.settings.LIMITS, System.nanoTime())) {
            event.addOnJoinCallback(() -> {
                if (!start(player, id)) player.disconnect(pool.busy);
            });
        }
    }

    private boolean start(Player player, Admission.Identity id) {
        CoursePool pool = current;
        if (pool == null || !player.isActive() || !admission.acquire(id.address(), pool.settings.LIMITS, System.nanoTime())) {
            return false;
        }
        var course = pool.acquire();
        if (course == null) {
            admission.release(id.address());
            return false;
        }
        var session = new FilterSessionHandler(this, player, id, pool, course);
        if (sessions.putIfAbsent(player, session) != null) {
            session.onDisconnect();
            return false;
        }
        admission.forget(id);
        try {
            pool.limbo.spawnPlayer(player, session);
            return true;
        } catch (RuntimeException failure) {
            session.onDisconnect();
            player.disconnect(pool.busy);
            logger.error("Cannot start parkour", failure);
            return false;
        }
    }

    void remember(Admission.Identity identity) {
        CoursePool pool = current;
        if (pool != null) admission.remember(identity, pool.settings.LIMITS, System.nanoTime());
    }

    private synchronized Component reload() {
        Settings.validateFile(configFile);
        var settings = new Settings();
        if (settings.load(configFile) == YamlConfig.LoadResult.FAIL
                || settings.reload(configFile, settings.PREFIX) == YamlConfig.LoadResult.FAIL) {
            throw new IllegalArgumentException("Invalid config.yml");
        }
        CoursePool replacement = new CoursePool(factory, settings);
        CoursePool previous = current;
        current = replacement;
        admission.clearVerified();
        if (previous != null) previous.retire();
        return replacement.reloaded;
    }

    @Subscribe
    public synchronized void shutdown(ProxyShutdownEvent event) {
        if (timer != null) timer.cancel();
        CoursePool previous = current;
        current = null;
        if (previous != null) previous.retire();
        sessions.values().forEach(FilterSessionHandler::onDisconnect);
    }
}
