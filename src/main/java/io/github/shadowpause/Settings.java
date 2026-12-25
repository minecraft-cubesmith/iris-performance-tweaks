package io.github.shadowpause;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Properties;

/** The settings and their file. Changes of the file are picked up while the game runs. */
public final class Settings {
    /** With this distance, no entity is part of the saved map. */
    public static final int ALL_ENTITIES = 128;
    private static final long CHECK_INTERVAL = 1_000_000_000L;

    private final Path file;
    private FileTime modified;
    private long nextCheck;
    private boolean checked;

    public boolean enabled = true;
    public int secondsAt32Chunks = 5;
    public int longestWait = 10;
    public int sunPixels = 1;
    public int viewMargin = 25;
    public int blocks = 4;
    public boolean translucentShadows = true;
    public int entityBlocks = 32;
    public boolean drawEntitiesTwice = false;

    public Settings(Path file) {
        this.file = file;
    }

    /** Reads the file again if it has changed. Looks at most once per second. */
    public void refresh(long now) {
        if (checked && now - nextCheck < 0) {
            return;
        }
        checked = true;
        nextCheck = now + CHECK_INTERVAL;
        try {
            if (Files.notExists(file)) {
                save();
                return;
            }
            FileTime current = Files.getLastModifiedTime(file);
            if (!current.equals(modified)) {
                modified = current;
                load();
            }
        } catch (IOException | IllegalArgumentException exception) {
            System.out.println("[Shadow Pause] Cannot read " + file + ": " + exception);
        }
    }

    /** Writes the current values. */
    public void save() {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, """
                # Shadow Pause. Changes apply within a second, no restart needed.
                # The same settings are in the video settings.

                enabled=%s

                # How long a change may wait until its shadow is drawn: this many seconds
                # x distance in chunks / 32. Changes next to the camera never wait.
                seconds_at_32_chunks=%d

                # No change waits longer than this many seconds, however far away it is.
                longest_wait_seconds=%d

                # The sun may move the shadow of a tree by this many pixels of a block
                # texture until shadows are drawn again. A block has 16 of them.
                sun_pixels=%d

                # Shadows are drawn this many degrees beyond the borders of the screen.
                view_margin_degrees=%d

                # Terrain shadows are drawn again after the camera has moved this far.
                blocks=%d

                # Coloured shadows of water and glass.
                translucent_shadows=%s

                # Shadows of entities up to this distance are drawn in every frame, others
                # together with the terrain. 128 means all of them in every frame.
                entity_blocks=%d

                # Only for shader packs that lose the shadows of entities without it.
                draw_entities_twice=%s
                """.formatted(enabled, secondsAt32Chunks, longestWait, sunPixels, viewMargin, blocks, translucentShadows, entityBlocks,
                    drawEntitiesTwice));
            modified = Files.getLastModifiedTime(file);
        } catch (IOException exception) {
            System.out.println("[Shadow Pause] Cannot write " + file + ": " + exception);
        }
    }

    private void load() throws IOException {
        Properties values = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            values.load(reader);
        }
        boolean old = !values.containsKey("seconds_at_32_chunks");
        if (old && values.containsKey("seconds_at_64_chunks")) {
            // The same waits as in version 0.3.0, rounded up.
            int before = number(values, "seconds_at_64_chunks", 5, 0, 60);
            values.setProperty("seconds_at_32_chunks", String.valueOf((before + 1) / 2));
        }
        int newSeconds = number(values, "seconds_at_32_chunks", secondsAt32Chunks, 0, 60);
        int newLongest = number(values, "longest_wait_seconds", longestWait, 1, 60);
        int newPixels = number(values, "sun_pixels", sunPixels, 1, 16);
        int newMargin = number(values, "view_margin_degrees", viewMargin, 0, 60);
        int newBlocks = number(values, "blocks", blocks, 0, 16);
        int newEntityBlocks = number(values, "entity_blocks", entityBlocks, 8, ALL_ENTITIES);
        enabled = flag(values, "enabled", enabled);
        translucentShadows = flag(values, "translucent_shadows", translucentShadows);
        drawEntitiesTwice = flag(values, "draw_entities_twice", drawEntitiesTwice);
        entityBlocks = newEntityBlocks;
        secondsAt32Chunks = newSeconds;
        longestWait = newLongest;
        sunPixels = newPixels;
        viewMargin = newMargin;
        blocks = newBlocks;
        if (old) {
            save();
        }
    }

    private static int number(Properties values, String key, int fallback, int low, int high) {
        return Math.clamp(Integer.parseInt(values.getProperty(key, String.valueOf(fallback)).trim()), low, high);
    }

    private static boolean flag(Properties values, String key, boolean fallback) {
        return Boolean.parseBoolean(values.getProperty(key, String.valueOf(fallback)).trim());
    }
}
