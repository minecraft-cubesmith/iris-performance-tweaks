package io.github.shadowpause;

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
    /** Distance at which the setting for the longest wait applies. */
    private static final double REFERENCE_CHUNKS = 64.0;
    private static final long NEVER = Long.MAX_VALUE;
    private static final long SHORTEST_WAIT = 50_000_000L;
    private static final float WIDEST_HALF_ANGLE = (float) Math.toRadians(80);
    private static final float SUN_JUMP_DEGREES = 3.0f;

    private final Matrix4f matrix = new Matrix4f();
    private double x;
    private double y;
    private double z;
    private float sunAngle;
    private double chunks;
    private Object owner;
    private int distance;

    /** Rows of the camera rotation at the time of drawing, scaled to the drawn area. */
    private float rightX, rightY, rightZ, upX, upY, upZ, backX, backY, backZ;

    private long due;
    private long drawnAt;
    private boolean usable;

    /** Forgets the saved map. */
    public void invalidate() {
        usable = false;
    }

    /** Whether the saved map still covers everything that the camera sees. */
    public boolean canKeep(long now, Object owner, int distance, double x, double y, double z, Matrix4fc view,
                           Matrix4fc projection, float sunAngle, double blocks) {
        if (!usable || now - due >= 0 || owner != this.owner || distance != this.distance) {
            return false;
        }
        double dx = x - this.x;
        double dy = y - this.y;
        double dz = z - this.z;
        float sun = Math.abs(sunAngle - this.sunAngle);
        return dx * dx + dy * dy + dz * dz <= blocks * blocks
            && Math.min(sun, 360.0f - sun) <= SUN_JUMP_DEGREES
            && covers(view, projection);
    }

    /**
     * Remembers how the map was drawn.
     *
     * @param chunks radius of the drawn area
     * @param secondsAtReference wait for a change that is 64 chunks away
     */
    public void drawn(long now, Object owner, int distance, double chunks, double x, double y, double z, Matrix4fc view,
                      Matrix4fc projection, float margin, float sunAngle, Matrix4fc shadowModelView,
                      double secondsAtReference) {
        this.owner = owner;
        this.distance = distance;
        this.chunks = chunks;
        this.x = x;
        this.y = y;
        this.z = z;
        this.sunAngle = sunAngle;
        matrix.set(shadowModelView);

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
        due = now + Math.max(wait(chunks, secondsAtReference), SHORTEST_WAIT);
        usable = true;
    }

    /** A chunk section has changed. The farther away it is, the longer that can wait. */
    public void changed(long now, int sectionX, int sectionY, int sectionZ, double secondsAtReference) {
        if (!usable) {
            return;
        }
        double away = Math.max(Math.abs(sectionX + 0.5 - x / 16), Math.max(Math.abs(sectionY + 0.5 - y / 16),
            Math.abs(sectionZ + 0.5 - z / 16)));
        if (away > chunks + 1) {
            return;
        }
        long moment = away <= 1.5 ? now
            : Math.max(now + wait(away, secondsAtReference), drawnAt + SHORTEST_WAIT);
        if (moment - due < 0) {
            due = moment;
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

    private static long wait(double chunks, double secondsAtReference) {
        return (long) (secondsAtReference * chunks / REFERENCE_CHUNKS * 1e9);
    }
}
