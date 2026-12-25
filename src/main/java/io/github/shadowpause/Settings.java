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
    public int secondsAt64Chunks = 5;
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

                # How long the shadow of a block that is 64 chunks away may stay old.
                # Closer blocks wait less: 8 chunks away it is an eighth of this.
                seconds_at_64_chunks=%d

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
                """.formatted(enabled, secondsAt64Chunks, viewMargin, blocks, translucentShadows, entityBlocks,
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
        boolean old = !values.containsKey("entity_blocks");
        int newSeconds = number(values, "seconds_at_64_chunks", secondsAt64Chunks, 0, 60);
        int newMargin = number(values, "view_margin_degrees", viewMargin, 0, 60);
        int newBlocks = number(values, "blocks", blocks, 0, 16);
        int newEntityBlocks = number(values, "entity_blocks", entityBlocks, 8, ALL_ENTITIES);
        enabled = flag(values, "enabled", enabled);
        translucentShadows = flag(values, "translucent_shadows", translucentShadows);
        drawEntitiesTwice = flag(values, "draw_entities_twice", drawEntitiesTwice);
        entityBlocks = newEntityBlocks;
        secondsAt64Chunks = newSeconds;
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
