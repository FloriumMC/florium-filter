package im.aloweeed;

import net.elytrium.limboapi.api.Limbo;
import net.elytrium.limboapi.api.LimboFactory;
import net.elytrium.limboapi.api.player.GameMode;
import net.elytrium.limboapi.api.protocol.PreparedPacket;
import net.elytrium.limboapi.thirdparty.commons.kyori.serialization.Serializer;
import net.elytrium.limboapi.thirdparty.commons.kyori.serialization.Serializers;
import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

final class CoursePool {
    record Block(int x, int y, int z) {
        boolean standing(double px, double py, double pz) {
            // Player hitbox extends 0.3 blocks beyond the feet.
            return Math.abs(py - y - 1) < 0.01 && Math.abs(px - x - 0.5) < 0.8
                    && Math.abs(pz - z - 0.5) < 0.8;
        }
    }

    record Course(Block[] blocks, PreparedPacket chunk) {}

    private record Range(int min, int max) {
        static Range parse(String value, int lower, int upper) {
            String[] parts = value.split(":", -1);
            if (parts.length == 2) {
                int min = Integer.parseInt(parts[0].trim());
                int max = Integer.parseInt(parts[1].trim());
                if (min >= lower && min <= max && max <= upper) return new Range(min, max);
            }
            throw new IllegalArgumentException("Invalid generation range " + value);
        }

    }

    private static List<Block> steps(Range dx, Range dy, Range dz) {
        List<Block> choices = new ArrayList<>();
        for (int x = dx.min; x <= dx.max; x++) {
            for (int y = dy.min; y <= dy.max; y++) {
                for (int z = dz.min; z <= dz.max; z++) {
                    // Keep uphill jumps shorter than level sprint jumps.
                    if (x * x + z * z <= (y > 0 ? 13 : 20)) choices.add(new Block(x, y, z));
                }
            }
        }
        if (choices.isEmpty()) throw new IllegalArgumentException("Generation ranges require excessive jumps");
        return choices;
    }

    final Settings settings;
    final Serializer serializer;
    final Component title, subtitle, idle, timeout, failed, busy, invalid, reloaded;
    final Component[] attempts;
    final Limbo limbo;
    final PreparedPacket teleport;
    private final List<Course> courses = new ArrayList<>();
    private int users;
    private boolean retired;

    CoursePool(LimboFactory factory, Settings config) {
        settings = config;
        config.LIMITS.validate();
        serializer = new Serializer(Objects.requireNonNullElseGet(config.SERIALIZER.getSerializer(),
                Serializers.LEGACY_AMPERSAND::getSerializer));
        var strings = config.STRINGS;
        reloaded = serializer.deserialize(strings.RELOADED);
        title = serializer.deserialize(strings.TITLE);
        subtitle = serializer.deserialize(strings.SUBTITLE);
        idle = serializer.deserialize(strings.IDLE);
        timeout = serializer.deserialize(strings.TIMEOUT);
        failed = serializer.deserialize(strings.FAILED);
        busy = serializer.deserialize(strings.BUSY);
        invalid = serializer.deserialize(config.VALIDATE.SKIP_BLOCK_KICK);
        attempts = new Component[config.LIMITS.ATTEMPTS];
        for (int i = 0; i < attempts.length; i++) {
            attempts[i] = serializer.deserialize(strings.ATTEMPT.formatted(i + 1, attempts.length));
        }

        var gen = config.GENERATION;
        Range dx = Range.parse(gen.RANDOMIZE_X, -3, 3);
        Range dy = Range.parse(gen.RANDOMIZE_Y, -3, 1);
        Range dz = Range.parse(gen.RANDOMIZE_Z, 1, 4);
        var choices = steps(dx, dy, dz);
        var base = gen.PARKOUR_BLOCKS.stream().map(factory::createSimpleBlock).toList();
        var finish = gen.FINAL_PARKOUR_BLOCKS.stream().map(factory::createSimpleBlock).toList();
        if (base.isEmpty() || finish.isEmpty()) throw new IllegalArgumentException("Empty block list");

        var dimension = config.MAIN.DIMENSION_TYPE;
        var world = factory.createVirtualWorld(dimension, 8.5, 67, 0.5, 0, 0);
        limbo = factory.createLimbo(world).setName("FloriumFilter").setGameMode(GameMode.ADVENTURE)
                .setViewDistance(2).setSimulationDistance(2).setShouldUpdateTags(false);
        var packets = factory.getPacketFactory();
        PreparedPacket start = factory.createPreparedPacket();
        try {
            teleport = start.prepare(packets.createPositionRotationPacket(8.5, 67, 0.5, 0, 0, false, 0, false)).build();
            for (int i = 0; i < config.LIMITS.COURSES; i++) {
                var chunk = factory.createVirtualChunk(0, 0);
                List<Block> path = new ArrayList<>();
                int x = 8, y = 66, z = 0;
                while (z <= 14 && x >= 0 && x <= 15 && y >= 51 && path.size() < 15) {
                    path.add(new Block(x, y, z));
                    chunk.setBlock(x, y, z, pick(base));
                    Block step = pick(choices);
                    x += step.x;
                    y += step.y;
                    z += step.z;
                }
                Block last = path.getLast();
                chunk.setBlock(last.x, last.y, last.z, pick(finish));
                PreparedPacket packet = factory.createPreparedPacket();
                courses.add(new Course(path.toArray(Block[]::new), packet));
                packet.prepare(packets.createChunkDataPacket(chunk.getFullChunkSnapshot(), dimension)).build();
            }
        } catch (RuntimeException | Error failure) {
            start.release();
            disposeCourses();
            throw failure;
        }
    }

    private static <T> T pick(List<T> values) {
        return values.get(ThreadLocalRandom.current().nextInt(values.size()));
    }

    synchronized Course acquire() {
        if (retired) return null;
        users++;
        return pick(courses);
    }

    synchronized void release() {
        if (--users == 0 && retired) dispose();
    }

    synchronized void retire() {
        retired = true;
        if (users == 0) dispose();
    }

    private void dispose() {
        teleport.release();
        disposeCourses();
    }

    private void disposeCourses() {
        courses.forEach(course -> course.chunk.release());
        limbo.dispose();
    }
}
