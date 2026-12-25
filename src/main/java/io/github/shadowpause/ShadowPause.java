package io.github.shadowpause;

import java.util.Arrays;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.irisshaders.iris.gui.option.IrisVideoSettings;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.shadows.ShadowRenderer;
import net.irisshaders.iris.uniforms.CameraUniforms;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.uniforms.CelestialUniforms;
import net.irisshaders.iris.targets.RenderFramebuffer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3d;

/** Connects the schedule with Iris. All methods run on the render thread. */
public final class ShadowPause {
    /** What the shadow pass of Iris draws at the moment. */
    public enum Pass {
        /** Everything, as if this mod did not exist. */
        ORIGINAL,
        /** Terrain, block entities and distant entities, for the saved map. */
        TERRAIN,
        /** Close entities, on top of the saved map. */
        ENTITIES
    }

    public static final Settings SETTINGS =
        new Settings(FabricLoader.getInstance().getConfigDir().resolve("shadow-pause.properties"));
    public static final SavedMaps MAPS = new SavedMaps();

    private static final long REPORT_INTERVAL = 30_000_000_000L;
    private static final ShadowSchedule SCHEDULE = new ShadowSchedule();
    private static final Matrix4f WIDE = new Matrix4f();

    private static Pass pass = Pass.ORIGINAL;
    private static boolean active;
    private static boolean direct;
    private static boolean keeping;
    private static RenderFramebuffer redirect;
    private static boolean finished;
    private static Object owner;
    private static Vector3d camera = new Vector3d();
    private static float sunAngle;
    private static int frames;
    private static final int[] DRAWINGS = new int[ShadowSchedule.Cause.values().length];
    private static long terrainTime;
    private static long entityTime;
    private static long lastReport = System.nanoTime();

    private ShadowPause() {
    }

    /** Runs before Iris clears its textures and calculates its uniforms. */
    public static void beginFrame(ShadowRenderTargets targets) {
        long now = System.nanoTime();
        SETTINGS.refresh(now);
        keeping = false;
        pass = Pass.ORIGINAL;
        owner = targets;
        active = SETTINGS.enabled && SavedMaps.isSupported() && targets != null && IrisVideoSettings.shadowDistance > 0;
        if (!active) {
            SCHEDULE.invalidate();
            return;
        }
        boolean nowDirect = SETTINGS.translucentShadows && !SETTINGS.drawEntitiesTwice;
        if (nowDirect != direct) {
            direct = nowDirect;
            SCHEDULE.invalidate();
        }
        camera = CameraUniforms.getUnshiftedCameraPosition();
        sunAngle = ShadowRenderer.getSunAngle(CelestialUniforms.isDay());
        CapturedRenderingState state = CapturedRenderingState.INSTANCE;
        keeping = !targets.isFullClearRequired() && MAPS.belongsTo(targets)
            && SCHEDULE.canKeep(now, targets, IrisVideoSettings.shadowDistance, camera.x, camera.y, camera.z,
                state.getGbufferModelView(), state.getGbufferProjection(), sunAngle, SETTINGS.blocks);
        report(now);
    }

    /** Whether this frame uses a saved map. */
    public static boolean isKeeping() {
        return keeping;
    }

    public static Pass pass() {
        return pass;
    }

    /**
     * Whether close entities go straight into the map without translucent blocks. The other
     * map then stays untouched between two drawings of the terrain, and a frame needs one
     * copy instead of three.
     */
    public static boolean isDirect() {
        return direct;
    }

    /** Sends the depth of the render pass that is opened next to another texture. Null ends it. */
    public static void redirectDepth(RenderFramebuffer target) {
        redirect = target;
    }

    public static RenderFramebuffer redirectedDepth() {
        return redirect;
    }

    /** A distant entity, seen while the close ones are drawn. */
    public static void distantEntity(int x, int y, int z) {
        SCHEDULE.entityAt(x, y, z);
    }

    /** Whether the saved map has entities in it. */
    public static boolean savesDistantEntities() {
        return SETTINGS.entityBlocks < Settings.ALL_ENTITIES;
    }

    /** Whether the shadow of something at this place is drawn in every frame. */
    public static boolean isClose(int x, int y, int z) {
        if (!savesDistantEntities()) {
            return true;
        }
        double dx = x + 0.5 - camera.x;
        double dy = y + 0.5 - camera.y;
        double dz = z + 0.5 - camera.z;
        return dx * dx + dy * dy + dz * dz <= (double) SETTINGS.entityBlocks * SETTINGS.entityBlocks;
    }

    /** Draws the shadows of a frame. The action is the shadow pass of Iris. */
    public static void draw(ShadowRenderTargets targets, float halfPlaneLength, boolean voxelized, Runnable original) {
        if (!active || voxelized || targets != owner) {
            SCHEDULE.invalidate();
            original.run();
            return;
        }
        try {
            long start = System.nanoTime();
            if (!keeping) {
                drawTerrain(targets, halfPlaneLength, original);
                if (!finished) {
                    return;
                }
            }
            long middle = System.nanoTime();
            terrainTime += middle - start;
            pass = Pass.ENTITIES;
            SCHEDULE.beginEntities();
            original.run();
            long end = System.nanoTime();
            SCHEDULE.endEntities(end, SETTINGS.start / 100.0, SETTINGS.factor / 100.0,
            SETTINGS.longestWait);
            entityTime += end - middle;
        } finally {
            pass = Pass.ORIGINAL;
        }
    }

    private static void drawTerrain(ShadowRenderTargets targets, float halfPlaneLength, Runnable original) {
        MAPS.prepare(targets, !direct);
        DRAWINGS[SCHEDULE.cause().ordinal()]++;
        SCHEDULE.invalidate();
        finished = false;
        pass = Pass.TERRAIN;
        original.run();
        if (!finished) {
            return;
        }
        if (!direct) {
            MAPS.saveAll();
        }
        CapturedRenderingState state = CapturedRenderingState.INSTANCE;
        int distance = IrisVideoSettings.shadowDistance;
        SCHEDULE.drawn(System.nanoTime(), targets, distance, Math.min(distance, halfPlaneLength / 16), camera.x, camera.y,
            camera.z, state.getGbufferModelView(), state.getGbufferProjection(), margin(), sunAngle,
            ShadowRenderer.MODELVIEW, SETTINGS.sunPixels, SETTINGS.longestWait);
    }

    /** The shadow pass has reached its end. */
    public static void finish() {
        finished = true;
    }

    /** View that decides which chunks can cast visible shadows. */
    public static Matrix4fc view(Matrix4fc projection) {
        return pass == Pass.TERRAIN ? ShadowSchedule.widen(projection, margin(), WIDE) : projection;
    }

    /** Replaces a shadow matrix by the one of the saved map. */
    public static void moveMatrix(Matrix4f target) {
        SCHEDULE.matrixFor(camera.x, camera.y, camera.z, target);
    }

    /** The mesh of a chunk section was replaced. */
    public static void sectionChanged(int x, int y, int z) {
        SCHEDULE.changed(System.nanoTime(), x, y, z, SETTINGS.start / 100.0, SETTINGS.factor / 100.0,
            SETTINGS.longestWait);
    }

    /** The textures of Iris are deleted. */
    public static void targetsDeleted(ShadowRenderTargets targets) {
        if (MAPS.belongsTo(targets)) {
            SCHEDULE.invalidate();
            MAPS.release();
        }
    }

    private static float margin() {
        return (float) Math.toRadians(SETTINGS.viewMargin);
    }

    private static void report(long now) {
        frames++;
        if (now - lastReport >= REPORT_INTERVAL) {
            int drawings = 0;
            StringBuilder causes = new StringBuilder();
            for (ShadowSchedule.Cause cause : ShadowSchedule.Cause.values()) {
                int count = DRAWINGS[cause.ordinal()];
                drawings += count;
                if (count > 0) {
                    causes.append(causes.isEmpty() ? " (" : ", ").append(cause.name().toLowerCase(Locale.ROOT)).append(' ')
                        .append(count);
                }
            }
            causes.append(causes.isEmpty() ? "" : ")");
            System.out.println(String.format(Locale.ROOT,
                "[Shadow Pause] Terrain shadows drawn %d times in %d frames%s. CPU time: %.2f ms each, entities %.2f ms per frame",
                drawings, frames, causes, drawings == 0 ? 0 : terrainTime / 1e6 / drawings, entityTime / 1e6 / frames));
            lastReport = now;
            frames = 0;
            Arrays.fill(DRAWINGS, 0);
            terrainTime = 0;
            entityTime = 0;
        }
    }
}
