package io.github.shadowpause;

import java.util.Arrays;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Decides when the saved shadow map of the terrain has to be drawn again, and where it
 * belongs until then. This class does not know Iris, so that it can be tested alone.
 *
 * <p>It runs in every frame. It works with plain numbers and changes its own fields, so it
 * creates no objects.
 */
public final class ShadowSchedule {
    /** Why the terrain has to be drawn again. */
    public enum Cause {
        /** Nothing is saved, or it belongs to other settings. */
        NEW,
        /** The sun has moved the shadows far enough to notice. */
        SUN,
        /** The camera has moved or turned too far. */
        CAMERA,
        /** A chunk section has changed. */
        BLOCKS,
        /** A distant entity has moved. */
        ENTITIES,
        /** Nothing is known to have changed, but the map has reached the longest wait. */
        AGE
    }

    /** Distance at which the setting for the wait applies. */
    private static final double REFERENCE_CHUNKS = 32.0;
    private static final long SHORTEST_WAIT = 50_000_000L;
    private static final float WIDEST_HALF_ANGLE = (float) Math.toRadians(80);
    /** Height in blocks of the tree that the setting for the sun is about. */
    private static final double TREE = 8.0;
    /** The sun needs 0.33 seconds for the smallest step. Only a low sun gets there. */
    private static final double SMALLEST_SUN_STEP = 0.1;
    private static final double LARGEST_SUN_STEP = 3.0;
    /** Distant entities are told apart by their distance in chunks. */
    private static final int RINGS = 33;

    private final Matrix4f matrix = new Matrix4f();
    private double x;
    private double y;
    private double z;
    private float sunAngle;
    private double sunStep;
    private double chunks;
    private Object owner;
    private int distance;

    /** Rows of the camera rotation at the time of drawing, scaled to the drawn area. */
    private float rightX, rightY, rightZ, upX, upY, upZ, backX, backY, backZ;

    private long due;
    private long drawnAt;
    private boolean usable;
    private Cause cause = Cause.NEW;
    private Cause dueCause = Cause.AGE;

    /** One number for each ring, made of the places of its entities. */
    private long[] entities = new long[RINGS];
    private long[] savedEntities = new long[RINGS];
    private boolean entitiesKnown;

    /** Forgets the saved map. */
    public void invalidate() {
        usable = false;
        cause = Cause.NEW;
    }

    /** Why {@link #canKeep} has said no. */
    public Cause cause() {
        return cause;
    }

    /** Whether the saved map still covers everything that the camera sees. */
    public boolean canKeep(long now, Object owner, int distance, double x, double y, double z, Matrix4fc view,
                           Matrix4fc projection, float sunAngle, double blocks) {
        if (!usable || owner != this.owner || distance != this.distance) {
            cause = Cause.NEW;
            return false;
        }
        if (now - due >= 0) {
            cause = dueCause;
            return false;
        }
        double dx = x - this.x;
        double dy = y - this.y;
        double dz = z - this.z;
        float sun = Math.abs(sunAngle - this.sunAngle);
        if (Math.min(sun, 360.0f - sun) >= sunStep) {
            cause = Cause.SUN;
            return false;
        }
        cause = Cause.CAMERA;
        return dx * dx + dy * dy + dz * dz <= blocks * blocks && covers(view, projection);
    }

    /**
     * Remembers how the map was drawn.
     *
     * @param chunks radius of the drawn area
     * @param sunPixels how far the sun may move a shadow, in pixels of a block texture
     * @param longestWait seconds until the map is drawn again without a reason
     */
    public void drawn(long now, Object owner, int distance, double chunks, double x, double y, double z, Matrix4fc view,
                      Matrix4fc projection, float margin, float sunAngle, Matrix4fc shadowModelView,
                      double sunPixels, double longestWait) {
        this.owner = owner;
        this.distance = distance;
        this.chunks = chunks;
        this.x = x;
        this.y = y;
        this.z = z;
        this.sunAngle = sunAngle;
        matrix.set(shadowModelView);
        sunStep = sunStep(shadowModelView.m12(), sunPixels);

        float horizontal = widen(projection.m00(), margin);
        float vertical = widen(projection.m11(), margin);
        rightX = view.m00() * horizontal;
        rightY = view.m10() * horizontal;
        rightZ = view.m20() * horizontal;
        upX = view.m01() * vertical;
        upY = view.m11() * vertical;
        upZ = view.m21() * vertical;
        backX = view.m02();
        backY = view.m12();
        backZ = view.m22();

        drawnAt = now;
        due = now + Math.max((long) (longestWait * 1e9), SHORTEST_WAIT);
        dueCause = Cause.AGE;
        entitiesKnown = false;
        usable = true;
    }

    /** A chunk section has changed. The farther away it is, the longer that can wait. */
    public void changed(long now, int sectionX, int sectionY, int sectionZ, double secondsAtReference, double longestWait) {
        if (!usable) {
            return;
        }
        double away = Math.max(Math.abs(sectionX + 0.5 - x / 16), Math.max(Math.abs(sectionY + 0.5 - y / 16),
            Math.abs(sectionZ + 0.5 - z / 16)));
        if (away > chunks + 1) {
            return;
        }
        drawAfter(away <= 1.5 ? now : Math.max(now + wait(away, secondsAtReference, longestWait), drawnAt + SHORTEST_WAIT),
            Cause.BLOCKS);
    }

    private void drawAfter(long moment, Cause reason) {
        if (moment - due < 0) {
            due = moment;
            dueCause = reason;
        }
    }

    /**
     * The angle in degrees that the sun may move. The shadow of a low sun is longer and
     * moves faster, so it gets smaller steps.
     *
     * @param height sine of the angle between the sun and the horizon
     */
    static double sunStep(double height, double pixels) {
        return Math.clamp(Math.toDegrees(pixels / 16 * height * height / TREE), SMALLEST_SUN_STEP, LARGEST_SUN_STEP);
    }

    /** Before the entities of a frame are looked at. */
    public void beginEntities() {
        Arrays.fill(entities, 0);
    }

    /**
     * There is a distant entity in this block. The distance is measured from the place where
     * the map was drawn, so that walking alone does not look like a change.
     */
    public void entityAt(int blockX, int blockY, int blockZ) {
        double dx = blockX + 0.5 - x;
        double dy = blockY + 0.5 - y;
        double dz = blockZ + 0.5 - z;
        int ring = Math.min((int) (Math.sqrt(dx * dx + dy * dy + dz * dz) / 16), RINGS - 1);
        long place = blockX * 0x9E3779B97F4A7C15L ^ blockY * 0xC2B2AE3D27D4EB4FL ^ blockZ * 0x165667B19E3779F9L;
        place = (place ^ place >>> 32) * 0xD6E8FEB86659FD93L;
        entities[ring] += place ^ place >>> 29;
    }

    /** Compares distant entities with the saved map. Those that are closer wait less. */
    public void endEntities(long now, double secondsAtReference, double longestWait) {
        if (!usable) {
            return;
        }
        if (!entitiesKnown) {
            long[] other = savedEntities;
            savedEntities = entities;
            entities = other;
            entitiesKnown = true;
            return;
        }
        int ring = Arrays.mismatch(entities, savedEntities);
        if (ring >= 0) {
            drawAfter(Math.max(now + wait(ring, secondsAtReference, longestWait), drawnAt + SHORTEST_WAIT), Cause.ENTITIES);
        }
    }

    /**
     * Writes the matrix of the saved map to the target. Shaders use positions relative to
     * the camera, so the way that the camera has moved since then is added first.
     */
    public void matrixFor(double x, double y, double z, Matrix4f target) {
        target.set(matrix).translate((float) (x - this.x), (float) (y - this.y), (float) (z - this.z));
    }

    /** Makes the view that Iris uses to skip chunks wider, so that turning needs no new map. */
    public static Matrix4f widen(Matrix4fc projection, float margin, Matrix4f target) {
        float horizontal = widen(projection.m00(), margin) / projection.m00();
        float vertical = widen(projection.m11(), margin) / projection.m11();
        return target.set(projection)
            .m00(projection.m00() * horizontal).m10(projection.m10() * horizontal)
            .m20(projection.m20() * horizontal).m30(projection.m30() * horizontal)
            .m01(projection.m01() * vertical).m11(projection.m11() * vertical)
            .m21(projection.m21() * vertical).m31(projection.m31() * vertical);
    }

    private static float widen(float scale, float margin) {
        float half = (float) Math.atan(1.0f / Math.abs(scale));
        float wide = Math.max(half, Math.min(half + margin, WIDEST_HALF_ANGLE));
        return Math.copySign(1.0f / (float) Math.tan(wide), scale);
    }

    /** Tests the four corners of the screen. Both areas are convex, so that is enough. */
    private boolean covers(Matrix4fc view, Matrix4fc projection) {
        float horizontal = 1.0f / projection.m00();
        float vertical = 1.0f / projection.m11();
        return coversRay(view, horizontal, vertical) && coversRay(view, -horizontal, vertical)
            && coversRay(view, horizontal, -vertical) && coversRay(view, -horizontal, -vertical);
    }

    private boolean coversRay(Matrix4fc view, float right, float up) {
        float rayX = view.m00() * right + view.m01() * up - view.m02();
        float rayY = view.m10() * right + view.m11() * up - view.m12();
        float rayZ = view.m20() * right + view.m21() * up - view.m22();
        float depth = -(backX * rayX + backY * rayY + backZ * rayZ) * 1.0001f;
        return Math.abs(rightX * rayX + rightY * rayY + rightZ * rayZ) <= depth
            && Math.abs(upX * rayX + upY * rayY + upZ * rayZ) <= depth;
    }

    private static long wait(double chunks, double secondsAtReference, double longestWait) {
        return (long) (Math.min(secondsAtReference * chunks / REFERENCE_CHUNKS, longestWait) * 1e9);
    }
}
