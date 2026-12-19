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
    private static final String FILE_NAME = "client_preferences.json";

    private boolean hasSeenWelcomeMessage = false;
    private boolean preserveUnitPreferences = true;
    private ApiModelTypes.RateUnit preferredTimeUnit = ApiModelTypes.RateUnit.PER_SECOND;
    private ApiModelTypes.FluidUnit preferredFluidUnitMode = ApiModelTypes.FluidUnit.AUTO;
    private boolean loaded = false;

    private ClientPrefs() {}

    public static ClientPrefs getInstance() {
        return INSTANCE;
    }

    public synchronized void ensureLoaded() {
        if (!loaded) {
            load();
        }
    }

    public synchronized boolean isWelcomeMessageSeen() {
        ensureLoaded();
        return hasSeenWelcomeMessage;
    }

    public synchronized void markWelcomeMessageSeen() {
        ensureLoaded();
        if (!this.hasSeenWelcomeMessage) {
            this.hasSeenWelcomeMessage = true;
            save();
        }
    }

    public synchronized void setWelcomeMessageSeen(boolean seen) {
        ensureLoaded();
        this.hasSeenWelcomeMessage = seen;
        save();
    }

    public synchronized boolean isPreserveUnitPreferences() {
        ensureLoaded();
        return preserveUnitPreferences;
    }

    public synchronized void setPreserveUnitPreferences(boolean preserve) {
        ensureLoaded();
        this.preserveUnitPreferences = preserve;
        save();
    }

    public synchronized ApiModelTypes.RateUnit getPreferredTimeUnit() {
        ensureLoaded();
        return preferredTimeUnit != null ? preferredTimeUnit : ApiModelTypes.RateUnit.PER_SECOND;
    }

    public synchronized void setPreferredTimeUnit(ApiModelTypes.RateUnit unit) {
        ensureLoaded();
        if (unit != null) {
            this.preferredTimeUnit = unit;
            save();
        }
    }

    public synchronized ApiModelTypes.FluidUnit getPreferredFluidUnitMode() {
        ensureLoaded();
        return preferredFluidUnitMode != null ? preferredFluidUnitMode : ApiModelTypes.FluidUnit.AUTO;
    }

    public synchronized void setPreferredFluidUnitMode(ApiModelTypes.FluidUnit mode) {
        ensureLoaded();
        if (mode != null) {
            this.preferredFluidUnitMode = mode;
            save();
        }
    }

    public synchronized void onTimeUnitChanged(ApiModelTypes.RateUnit unit) {
        ensureLoaded();
        if (preserveUnitPreferences && unit != null) {
            this.preferredTimeUnit = unit;
            save();
        }
    }

    public synchronized void onFluidUnitModeChanged(ApiModelTypes.FluidUnit mode) {
        ensureLoaded();
        if (preserveUnitPreferences && mode != null) {
            this.preferredFluidUnitMode = mode;
            save();
        }
    }

    public synchronized void applyPreferencesTo(ApiStorage bm) {
        ensureLoaded();
        if (bm == null) return;
        if (this.preserveUnitPreferences) {
            bm.setTimeUnit(getPreferredTimeUnit());
            bm.setFluidUnitMode(getPreferredFluidUnitMode());
            ClientGuiFormat.setActiveTimeUnit(getPreferredTimeUnit());
            ClientGuiFormat.setActiveFluidUnitMode(getPreferredFluidUnitMode());
        } else {
            ClientGuiFormat.setActiveTimeUnit(bm.getTimeUnit());
            ClientGuiFormat.setActiveFluidUnitMode(bm.getFluidUnitMode());
        }
    }

    public synchronized void load() {
        this.loaded = true;
        File file = getPreferencesFile();
        if (file == null || !file.exists()) {
            return;
        }

        try (FileReader reader = new FileReader(file, StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            if (json.has("hasSeenWelcomeMessage")) {
                this.hasSeenWelcomeMessage = json.get("hasSeenWelcomeMessage").getAsBoolean();
            }
            if (json.has("preserveUnitPreferences")) {
                this.preserveUnitPreferences = json.get("preserveUnitPreferences").getAsBoolean();
            }
            if (json.has("preferredTimeUnit")) {
                try {
                    this.preferredTimeUnit = ApiModelTypes.RateUnit.valueOf(json.get("preferredTimeUnit").getAsString());
                } catch (Exception ignored) {}
            }
            if (json.has("preferredFluidUnitMode")) {
                try {
                    this.preferredFluidUnitMode = ApiModelTypes.FluidUnit.valueOf(json.get("preferredFluidUnitMode").getAsString());
                } catch (Exception ignored) {}
            }
        } catch (Throwable t) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to load client preferences: {}", t.getMessage());
        }
    }

    public synchronized void save() {
        File file = getPreferencesFile();
        if (file == null) return;

        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }

            JsonObject json = new JsonObject();
            json.addProperty("hasSeenWelcomeMessage", this.hasSeenWelcomeMessage);
            json.addProperty("preserveUnitPreferences", this.preserveUnitPreferences);
            json.addProperty("preferredTimeUnit", getPreferredTimeUnit().name());
            json.addProperty("preferredFluidUnitMode", getPreferredFluidUnitMode().name());

            try (FileWriter writer = new FileWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(json, writer);
            }
        } catch (Throwable t) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to save client preferences: {}", t.getMessage());
        }
    }

    public synchronized void resetForTesting() {
        this.hasSeenWelcomeMessage = false;
        this.preserveUnitPreferences = true;
        this.preferredTimeUnit = ApiModelTypes.RateUnit.PER_SECOND;
        this.preferredFluidUnitMode = ApiModelTypes.FluidUnit.AUTO;
        this.loaded = true;
        File file = getPreferencesFile();
        if (file != null && file.exists()) {
            file.delete();
        }
    }

    private File getPreferencesFile() {
        try {
            File dir = ApiStorage.getInstance().getSaveDirectory();
            return new File(dir, FILE_NAME);
        } catch (Throwable t) {
            return new File(FILE_NAME);
        }
    }
}
