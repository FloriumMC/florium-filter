package im.aloweeed;

import net.elytrium.limboapi.api.chunk.Dimension;
import net.elytrium.limboapi.thirdparty.commons.config.YamlConfig;
import net.elytrium.limboapi.thirdparty.commons.kyori.serialization.Serializers;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class Settings extends YamlConfig {
    // YamlConfig silently replaces malformed numeric values with defaults on reload.
    static void validateFile(Path file) {
        if (Files.notExists(file)) return;
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try (var reader = Files.newBufferedReader(file)) {
            Object root = new Yaml(new SafeConstructor(options)).load(reader);
            if (!(root instanceof Map<?, ?> config)) throw new IllegalArgumentException("Invalid config.yml");
            if (!config.containsKey("limits")) return;
            if (!(config.get("limits") instanceof Map<?, ?> limits)) {
                throw new IllegalArgumentException("Expected a mapping for limits");
            }
            for (var entry : limits.entrySet()) {
                if (!(entry.getValue() instanceof Integer)) {
                    throw new IllegalArgumentException("Expected an integer for limits." + entry.getKey());
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @Comment({
            "Made by t.me/alow3d_dev",
            "",
            "Available serializers:",
            "LEGACY_AMPERSAND - \"&c&lExample &c&9Text\".",
            "LEGACY_SECTION - \"§c§lExample §c§9Text\".",
            "MINIMESSAGE - \"<bold><red>Example</red> <blue>Text</blue></bold>\". (https://webui.adventure.kyori.net/)",
            "GSON - \"[{\"text\":\"Example\",\"bold\":true,\"color\":\"red\"},{\"text\":\" \",\"bold\":true},{\"text\":\"Text\",\"bold\":true,\"color\":\"blue\"}]\". (https://minecraft.tools/en/json_text.php/)",
            "GSON_COLOR_DOWNSAMPLING - Same as GSON, but uses downsampling."
    })
    public Serializers SERIALIZER = Serializers.MINIMESSAGE;
    public String PREFIX = "<gradient:#8EF56A:#37D67A:#00C2A8>FloriumFilter";

    @Create
    public MAIN MAIN;

    public static class MAIN {
        @Comment({
                "Dimension types:",
                "OVERWORLD, NETHER, THE_END"
        })
        public Dimension DIMENSION_TYPE = Dimension.OVERWORLD;
    }

    @Create
    public STRINGS STRINGS;

    @Comment("Leave empty to disable")
    public static class STRINGS {
        public String IDLE = "{PRFX}{NL}<red>Вы слишком долго не двигались.";
        public String TIMEOUT = "{PRFX}{NL}<red>Время на прохождение паркура истекло.";
        public String FAILED = "{PRFX}{NL}<red>Попытки закончились. Попробуйте снова.";
        public String BUSY = "{PRFX}{NL}<yellow>Слишком много подключений. Попробуйте позже.";
        public String ATTEMPT = "<yellow>Попытка %d из %d";
        public String TITLE = "{PRFX}";
        public String SUBTITLE = "<gray>пройдите паркур";
        public String RELOADED = "{PRFX} <gray>- <green>Конфиг перезагружен";
        public String SENT_FILTER = "{PRFX} <gray>- <green>Игрок <white>%s</white> отправлен в бот-фильтр";
        public String NOT_FOUND = "{PRFX} <gray>- <red>Игрок не найден";
    }
    @Create
    public LIMITS LIMITS;

    public static class LIMITS {
        public int ATTEMPTS = 3;
        public int TIMEOUT_SECONDS = 120;
        public int IDLE_SECONDS = 30;
        public int COURSES = 16;
        public int MAX_ACTIVE = 3500;
        public int MAX_ACTIVE_PER_IP = 4;
        public int STARTS_PER_SECOND = 120;
        public int STARTS_PER_IP_PER_SECOND = 3;
        public int MOVEMENT_PACKETS_PER_SECOND = 120;
        public int VERIFIED_MINUTES = 60;
        public int VERIFIED_CAPACITY = 20000;

        void validate() {
            if (ATTEMPTS < 1 || ATTEMPTS > 100 || TIMEOUT_SECONDS < 1 || IDLE_SECONDS < 1
                    || COURSES < 1 || COURSES > 64 || MAX_ACTIVE < 1 || MAX_ACTIVE_PER_IP < 1
                    || STARTS_PER_SECOND < 1 || STARTS_PER_IP_PER_SECOND < 1
                    || MOVEMENT_PACKETS_PER_SECOND < 1 || VERIFIED_MINUTES < 0
                    || VERIFIED_MINUTES > 525600 || VERIFIED_CAPACITY < 1) {
                throw new IllegalArgumentException("Invalid limits in config.yml");
            }
        }
    }

    @Create
    public VALIDATE VALIDATE;

    @Comment("Reject large position jumps and landing on the finish before all checkpoints")
    public static class VALIDATE {
        public boolean ENABLED = true;
        public String SKIP_BLOCK_KICK = "{PRFX}{NL}<red>похоже вы бот :(";
    }
    @Create
    public GENERATION GENERATION;

    @Comment("Parkour generation settings")
    public static class GENERATION {
        @Comment({
                "Distance between blocks by \"width\"",
                "Highly recommended to not change it (if value will be so small players can skip blocks and validate check will be so angry >:x)"
        })
        public String RANDOMIZE_X = "-2:2";
        @Comment({
                "Distance between blocks by \"length\"",
                "Highly recommended to not change it (if value will be so small players can skip blocks and validate check will be so angry >:x)",
                "NOTE: value must be positive"
        })
        public String RANDOMIZE_Z = "3:4";
        @Comment({
                "Distance between blocks by Y",
                "Highly recommended to not change it (if value will be so small players can skip blocks and validate check will be so angry >:x)"
        })
        public String RANDOMIZE_Y = "-1:1";

        @Comment({
                "====== BLOCK LISTS ======",
                "",
                "FloriumFilter uses limbo api so you need to define block like that - minecraft:oak_log[axis=y]",
                "if you don't know block name you can use F3+H in game + debug stick",
                "",
                "Base parkour blocks"
        })
        public List<String> PARKOUR_BLOCKS = new ArrayList<>(List.of(
                "minecraft:stone",
                "minecraft:cobblestone",
                "minecraft:mossy_cobblestone",
                "minecraft:stone_bricks",
                "minecraft:mossy_stone_bricks",
                "minecraft:bricks",
                "minecraft:andesite",
                "minecraft:diorite",
                "minecraft:granite",
                "minecraft:deepslate",
                "minecraft:cobbled_deepslate",
                "minecraft:deepslate_bricks",
                "minecraft:deepslate_tiles"
        ));
        @Comment({
                "Final parkour block if you want randomize just put values like in parkour_blocks"
        })
        public List<String> FINAL_PARKOUR_BLOCKS = new ArrayList<>(List.of(
                "minecraft:gold_block"
        ));
    }
}
