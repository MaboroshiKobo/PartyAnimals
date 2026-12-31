package org.maboroshi.partyanimals.hook.migration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.maboroshi.partyanimals.PartyAnimals;
import org.maboroshi.partyanimals.util.Log;

public class PinataPartyMigration {
    private final PartyAnimals plugin;

    public PinataPartyMigration(PartyAnimals plugin) {
        this.plugin = plugin;
    }

    public void migrate() {
        Path legacyFile = plugin.getDataPath().resolve("data.yml");
        if (Files.notExists(legacyFile)) {
            Log.error("Migration failed: data.yml not found in plugin folder.");
            return;
        }

        YamlConfiguration oldData = YamlConfiguration.loadConfiguration(legacyFile.toFile());
        ConfigurationSection section = oldData.getConfigurationSection("player-votes");

        if (section == null || section.getKeys(false).isEmpty()) {
            Log.warn("Migration: No 'player-votes' section found in data.yml.");
            return;
        }

        Log.info("Migration: Starting import of " + section.getKeys(false).size() + " records...");

        String votesTable = plugin.getConfiguration().getMainConfig().database.tablePrefix + "votes";
        String sql =
                "INSERT INTO " + votesTable + " (uuid, username, service, amount, timestamp) VALUES (?, ?, ?, ?, ?);";

        try (Connection conn = plugin.getDatabaseManager().getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement stmt = conn.prepareStatement(sql)) {
                for (String uuidStr : section.getKeys(false)) {
                    int votes = section.getInt(uuidStr);
                    if (votes <= 0) continue;

                    stmt.setString(1, uuidStr);
                    stmt.setString(2, "Legacy-Player");
                    stmt.setString(3, "PinataParty-Migration");
                    stmt.setInt(4, votes);
                    stmt.setLong(5, 0L);
                    stmt.addBatch();
                }
                stmt.executeBatch();
                conn.commit();
                Log.info("Migration: Successfully imported legacy data.");
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            Log.error("Database error during migration: " + e.getMessage());
            return;
        }

        Path backup = plugin.getDataPath().resolve("data.yml.converted");
        try {
            Files.move(legacyFile, backup, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Log.warn("Migration completed, but failed to rename data.yml: " + e.getMessage());
        }
    }
}
