package com.gtceu.calcboard;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;

/**
 * Manages persistent client-wide preferences and one-time state flags across worlds and servers.
 */
public final class ClientPrefs {
    private static final ClientPrefs INSTANCE = new ClientPrefs();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private boolean hasSeenWelcomeMessage = false;
    private boolean preserveUnitPreferences = true;
    private CoreModelTypes.RateUnit preferredTimeUnit = CoreModelTypes.RateUnit.PER_SECOND;
    private CoreModelTypes.FluidUnit preferredFluidUnitMode = CoreModelTypes.FluidUnit.AUTO;
    private boolean loaded = false;

    private ClientPrefs() {}

    public static ClientPrefs getInstance() {
        return INSTANCE;
    }

    public synchronized void ensureLoaded() {
        if (!loaded) load();
    }

    public synchronized boolean isWelcomeMessageSeen() {
        ensureLoaded();
        return hasSeenWelcomeMessage;
    }

    public synchronized void markWelcomeMessageSeen() {
        ensureLoaded();
        if (!hasSeenWelcomeMessage) {
            hasSeenWelcomeMessage = true;
            save();
        }
    }

    public synchronized boolean isPreserveUnitPreferences() {
        ensureLoaded();
        return preserveUnitPreferences;
    }

    public synchronized void setPreserveUnitPreferences(boolean preserve) {
        ensureLoaded();
        preserveUnitPreferences = preserve;
        save();
    }

    public synchronized void onTimeUnitChanged(CoreModelTypes.RateUnit unit) {
        ensureLoaded();
        if (preserveUnitPreferences && unit != null) {
            preferredTimeUnit = unit;
            save();
        }
    }

    public synchronized void onFluidUnitModeChanged(CoreModelTypes.FluidUnit mode) {
        ensureLoaded();
        if (preserveUnitPreferences && mode != null) {
            preferredFluidUnitMode = mode;
            save();
        }
    }

    public synchronized void applyPreferencesTo(CoreStorage bm) {
        ensureLoaded();
        if (preserveUnitPreferences) {
            bm.setTimeUnit(preferredTimeUnit);
            bm.setFluidUnitMode(preferredFluidUnitMode);
        }
        ClientGuiFormat.setActiveTimeUnit(bm.getTimeUnit());
        ClientGuiFormat.setActiveFluidUnitMode(bm.getFluidUnitMode());
    }

    private void load() {
        loaded = true;
        File file = preferencesFile();
        if (!file.exists()) return;

        try (FileReader reader = new FileReader(file, StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            if (json.has("hasSeenWelcomeMessage")) {
                hasSeenWelcomeMessage = json.get("hasSeenWelcomeMessage").getAsBoolean();
            }
            if (json.has("preserveUnitPreferences")) {
                preserveUnitPreferences = json.get("preserveUnitPreferences").getAsBoolean();
            }
            try {
                preferredTimeUnit = CoreModelTypes.RateUnit.valueOf(json.get("preferredTimeUnit").getAsString());
            } catch (Exception ignored) {}
            try {
                preferredFluidUnitMode = CoreModelTypes.FluidUnit.valueOf(json.get("preferredFluidUnitMode").getAsString());
            } catch (Exception ignored) {}
        } catch (Throwable t) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to load client preferences: {}", t.getMessage());
        }
    }

    private void save() {
        JsonObject json = new JsonObject();
        json.addProperty("hasSeenWelcomeMessage", hasSeenWelcomeMessage);
        json.addProperty("preserveUnitPreferences", preserveUnitPreferences);
        json.addProperty("preferredTimeUnit", preferredTimeUnit.name());
        json.addProperty("preferredFluidUnitMode", preferredFluidUnitMode.name());
        try (FileWriter writer = new FileWriter(preferencesFile(), StandardCharsets.UTF_8)) {
            GSON.toJson(json, writer);
        } catch (Throwable t) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to save client preferences: {}", t.getMessage());
        }
    }

    /** getSaveDirectory() creates the folder, so save() needs no mkdirs. */
    private File preferencesFile() {
        return new File(CoreStorage.getInstance().getSaveDirectory(), "client_preferences.json");
    }
}
