package org.maboroshi.partyanimals.config;

import de.exlll.configlib.ConfigLib;
import de.exlll.configlib.NameFormatters;
import de.exlll.configlib.YamlConfigurationProperties;
import de.exlll.configlib.YamlConfigurations;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.maboroshi.partyanimals.config.settings.MainConfig;
import org.maboroshi.partyanimals.config.settings.MainConfig.MainConfiguration;
import org.maboroshi.partyanimals.config.settings.MessageConfig;
import org.maboroshi.partyanimals.config.settings.PinataConfig;
import org.maboroshi.partyanimals.config.settings.PinataConfig.PinataConfiguration;
import org.maboroshi.partyanimals.util.Log;

public class ConfigManager {
    private final Path dataPath;

    private MainConfiguration mainConfig;
    private Map<String, PinataConfiguration> pinataConfigs;
    private MessageConfig messageConfig;

    public static final YamlConfigurationProperties PROPERTIES = ConfigLib.BUKKIT_DEFAULT_PROPERTIES.toBuilder()
            .setNameFormatter(NameFormatters.LOWER_KEBAB_CASE)
            .build();

    public ConfigManager(Path dataPath) {
        this.dataPath = dataPath;
        this.pinataConfigs = new HashMap<>();
    }

    public void loadConfig() {
        this.mainConfig = MainConfig.load(dataPath);
        loadPinataConfigs();
    }

    private void loadPinataConfigs() {
        pinataConfigs.clear();

        Path pinataFolder = dataPath.resolve("pinatas");
        try {
            Files.createDirectories(pinataFolder);
        } catch (IOException e) {
            Log.error("Failed to create pinatas directory: " + e.getMessage());
            return;
        }

        Path defaultPinata = pinataFolder.resolve("default.yml");
        if (Files.notExists(defaultPinata)) {
            PinataConfig.load(defaultPinata);
        }

        try (Stream<Path> files = Files.list(pinataFolder)) {
            files.filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(".yml"))
                    .forEach(file -> {
                        String fileName = file.getFileName().toString();
                        if (fileName.contains(" ")) {
                            Log.warn("Pinata config file '"
                                    + fileName
                                    + "' contains spaces in its name and will be skipped.");
                            return;
                        }
                        String id = fileName.substring(0, fileName.lastIndexOf('.'));
                        PinataConfiguration config = PinataConfig.load(file);
                        pinataConfigs.put(id, config);
                    });
        } catch (IOException e) {
            Log.error("Failed to list pinata config files: " + e.getMessage());
        }
    }

    public void loadMessages() {
        this.messageConfig = MessageConfig.load(dataPath);
    }

    public void saveConfig() {
        Path settingsPath = dataPath.resolve("config.yml");
        YamlConfigurations.save(settingsPath, MainConfiguration.class, mainConfig, PROPERTIES);

        for (Map.Entry<String, PinataConfiguration> entry : pinataConfigs.entrySet()) {
            Path path = dataPath.resolve("pinatas").resolve(entry.getKey() + ".yml");
            YamlConfigurations.save(path, PinataConfiguration.class, entry.getValue(), PROPERTIES);
        }
    }

    public void saveMessages() {
        Path path = dataPath.resolve("messages.yml");
        YamlConfigurations.save(path, MessageConfig.class, messageConfig, PROPERTIES);
    }

    public MainConfiguration getMainConfig() {
        return mainConfig;
    }

    public PinataConfiguration getPinataConfig(String id) {
        return pinataConfigs.get(id);
    }

    public Map<String, PinataConfiguration> getPinataConfigs() {
        return pinataConfigs;
    }

    public MessageConfig getMessageConfig() {
        return messageConfig;
    }
}
