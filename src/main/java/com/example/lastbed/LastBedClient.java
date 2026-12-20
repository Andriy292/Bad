package com.example.lastbed;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.client.player.LocalPlayer;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public class LastBedClient implements ClientModInitializer {
    public static final String MOD_ID = "lastbed";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type MAP_TYPE = new TypeToken<Map<String, SavedBed>>() {}.getType();
    private static final String[] ARROWS = {"\u2191", "\u2197", "\u2192", "\u2198", "\u2193", "\u2199", "\u2190", "\u2196"};

    /** What we store per world/server. */
    public static class SavedBed {
        public int x, y, z;
        public String dimension;
    }

    private Map<String, SavedBed> all = new HashMap<>();
    private String worldKey = null;
    private SavedBed current = null;

    @Override
    public void onInitializeClient() {
        loadFile();

        // When joining a world/server: pick its saved bed.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            worldKey = computeWorldKey(client);
            current = all.get(worldKey);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            worldKey = null;
            current = null;
        });

        // Detect sleeping.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            LocalPlayer player = client.player;
            if (player == null || worldKey == null || !player.isSleeping()) return;
            player.getSleepingPos().ifPresent(pos -> remember(player, pos));
        });

        // HUD.
        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath(MOD_ID, "bed_hud"),
                (graphics, tickCounter) -> {
                    Minecraft mc = Minecraft.getInstance();
                    LocalPlayer player = mc.player;
                    if (player == null || mc.options.hideGui) return;

                    String line;
                    if (current == null) {
                        line = "Bed: not set (sleep somewhere)";
                    } else if (!current.dimension.equals(dimName(player))) {
                        line = String.format("Bed: %d %d %d (%s)", current.x, current.y, current.z,
                                shortDim(current.dimension));
                    } else {
                        double dx = current.x + 0.5 - player.getX();
                        double dz = current.z + 0.5 - player.getZ();
                        int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
                        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
                        double rel = wrap(targetYaw - player.getYRot());
                        int idx = Math.floorMod((int) Math.round(rel / 45.0), 8);
                        line = String.format("Bed: %d %d %d  %s %dm", current.x, current.y, current.z,
                                ARROWS[idx], dist);
                    }
                    graphics.text(mc.font, line, 6, 6, 0xFFFFFFFF, true);
                });
    }

    private void remember(LocalPlayer player, BlockPos pos) {
        String dim = dimName(player);
        if (current != null && current.x == pos.getX() && current.y == pos.getY()
                && current.z == pos.getZ() && current.dimension.equals(dim)) return;
        SavedBed b = new SavedBed();
        b.x = pos.getX();
        b.y = pos.getY();
        b.z = pos.getZ();
        b.dimension = dim;
        current = b;
        all.put(worldKey, b);
        saveFile();
    }

    private static double wrap(double deg) {
        deg %= 360.0;
        if (deg >= 180.0) deg -= 360.0;
        if (deg < -180.0) deg += 360.0;
        return deg;
    }

    /** ResourceKey#toString looks like "ResourceKey[minecraft:dimension / minecraft:overworld]". */
    private static String dimName(LocalPlayer player) {
        return player.level().dimension().toString();
    }

    private static String shortDim(String full) {
        int i = full.lastIndexOf("/ ");
        String s = i >= 0 ? full.substring(i + 2) : full;
        return s.endsWith("]") ? s.substring(0, s.length() - 1) : s;
    }

    private static String computeWorldKey(Minecraft client) {
        if (client.getCurrentServer() != null) {
            return "server:" + client.getCurrentServer().ip;
        }
        if (client.getSingleplayerServer() != null) {
            return "sp:" + client.getSingleplayerServer().getWorldData().getLevelName();
        }
        return "unknown";
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("lastbed.json");
    }

    private void loadFile() {
        try {
            Path f = file();
            if (Files.exists(f)) {
                Map<String, SavedBed> m = GSON.fromJson(Files.readString(f), MAP_TYPE);
                if (m != null) all = m;
            }
        } catch (Exception ignored) {
        }
    }

    private void saveFile() {
        try {
            Files.writeString(file(), GSON.toJson(all, MAP_TYPE));
        } catch (IOException ignored) {
        }
    }
}
