package io.github.shadowpause;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Runs without a test framework: {@code java ShadowScheduleTest}. */
public final class ShadowScheduleTest {
    private static final Object OWNER = new Object();
    private static final Matrix4f PROJECTION = new Matrix4f().perspective((float) Math.toRadians(70), 16 / 9f, 0.05f, 512);
    private static final float MARGIN = (float) Math.toRadians(25);
    private static final double SECOND = 1e9;
    /** The light comes from 45 degrees above the horizon. */
    private static final Matrix4f LIGHT = new Matrix4f().rotateX((float) Math.toRadians(45));
    private static int checks;

    private static void check(boolean value, String name) {
        checks++;
        if (!value) {
            throw new AssertionError(name);
        }
    }

    private static Matrix4f view(double pitch, double yaw) {
        return new Matrix4f().rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw));
    }

    private static ShadowSchedule drawn(double pitch, double yaw, float sun) {
        ShadowSchedule schedule = new ShadowSchedule();
        schedule.drawn(0, OWNER, 32, 8, 100, 70, 5, view(pitch, yaw), PROJECTION, MARGIN, sun, LIGHT, 1, 10);
        return schedule;
    }

    private static boolean keeps(ShadowSchedule schedule, double seconds, Object owner, int distance, double x,
                                 double pitch, double yaw, float sun) {
        return schedule.canKeep((long) (seconds * SECOND), owner, distance, x, 70, 5, view(pitch, yaw), PROJECTION, sun, 4);
    }

    private static boolean keeps(ShadowSchedule schedule, double seconds) {
        return keeps(schedule, seconds, OWNER, 32, 100, 0, 0, 45);
    }

    /** Compares the test of four corners with many points on the screen. */
    private static void checkCoverage() {
        Random random = new Random(1);
        Matrix4f wide = ShadowSchedule.widen(PROJECTION, MARGIN, new Matrix4f());
        int kept = 0;
        for (int i = 0; i < 3000; i++) {
            double pitch = random.nextDouble(-89, 89);
            double yaw = random.nextDouble(360);
            double newPitch = Math.clamp(pitch + random.nextGaussian() * 15, -90, 90);
            double newYaw = yaw + random.nextGaussian() * 25;
            boolean result = keeps(drawn(pitch, yaw, 45), 0.1, OWNER, 32, 100, newPitch, newYaw, 45);
            Matrix4f back = new Matrix4f(PROJECTION).mul(view(newPitch, newYaw)).invert();
            Matrix4f old = new Matrix4f(wide).mul(view(pitch, yaw));
            boolean inside = true;
            for (int j = 0; j < 81; j++) {
                Vector3f point = back.transformProject(new Vector3f(j % 9 / 4f - 1, j / 9 / 4f - 1, 0.5f));
                org.joml.Vector4f clip = old.transform(new org.joml.Vector4f(point, 1));
                inside &= clip.w > 0 && Math.abs(clip.x) <= clip.w * 1.0002f && Math.abs(clip.y) <= clip.w * 1.0002f;
            }
            check(result == inside, "coverage from " + pitch + "/" + yaw + " to " + newPitch + "/" + newYaw);
            kept += result ? 1 : 0;
        }
        check(kept > 500 && kept < 2500, "both results occur: " + kept);
    }

    /** The shadow of a tree moves by a pixel at most, unless the sun is very low. */
    private static void checkSun() {
        for (int degrees = 30; degrees <= 90; degrees++) {
            double height = Math.sin(Math.toRadians(degrees));
            double step = ShadowSchedule.sunStep(height, 1);
            double before = 8 / Math.tan(Math.toRadians(degrees));
            double after = 8 / Math.tan(Math.toRadians(degrees - step));
            check(Math.abs(after - before) * 16 < 1.1, "sun at " + degrees + ": " + Math.abs(after - before) * 16);
        }
        check(ShadowSchedule.sunStep(0, 1) > 0.05, "a sun at the horizon does not ask for every frame");
        ShadowSchedule schedule = drawn(0, 0, 45);
        check(!keeps(schedule, 0.1, OWNER, 32, 100, 0, 0, 45.5f) && schedule.cause() == ShadowSchedule.Cause.SUN, "cause sun");
    }

    private static void frame(ShadowSchedule schedule, double seconds, int... blocksX) {
        schedule.beginEntities();
        for (int x : blocksX) {
            schedule.entityAt(x, 70, 5);
        }
        schedule.endEntities((long) (seconds * SECOND), 0.1, 1.4, 10);
    }

    private static void checkEntities() {
        ShadowSchedule still = drawn(0, 0, 45);
        for (int i = 0; i < 100; i++) {
            frame(still, i * 0.05, 150, 200);
        }
        check(keeps(still, 5), "entities that do not move need no new map");
        ShadowSchedule order = drawn(0, 0, 45);
        frame(order, 0, 150, 200);
        frame(order, 0.1, 200, 150);
        check(keeps(order, 5), "their order does not matter");
        // 50 blocks away is ring 3, 100 blocks is ring 6.
        ShadowSchedule near = drawn(0, 0, 45);
        frame(near, 0, 150, 200);
        frame(near, 0.1, 151, 200);
        check(keeps(near, 0.36) && !keeps(near, 0.39), "3 chunks away waits 0.27 seconds");
        check(near.cause() == ShadowSchedule.Cause.ENTITIES, "cause entities");
        ShadowSchedule far = drawn(0, 0, 45);
        frame(far, 0, 150, 200);
        frame(far, 0.1, 150, 201);
        check(keeps(far, 0.84) && !keeps(far, 0.87), "6 chunks away waits 0.75 seconds");
    }

    /** Counts drawings for a player who stands still from sunrise to sunset, 60 frames a second. */
    private static void simulateDay() {
        double tilt = Math.toRadians(15);
        for (int pixels : new int[]{1, 2, 4}) {
            StringBuilder line = new StringBuilder("sun_pixels=" + pixels + ", drawings in 30 s with the sun at");
            int total = 0;
            for (int start = 0; start < 180; start += 9) {
                ShadowSchedule schedule = new ShadowSchedule();
                int drawings = 0;
                for (int i = 0; i < 1800; i++) {
                    float sun = start + i * 0.3f / 60;
                    long now = i * 16_666_667L;
                    if (!schedule.canKeep(now, OWNER, 32, 100, 70, 5, view(0, 0), PROJECTION, sun, 4)) {
                        double height = Math.sin(Math.toRadians(sun)) * Math.cos(tilt);
                        Matrix4f light = new Matrix4f().rotateX((float) Math.asin(height));
                        schedule.drawn(now, OWNER, 32, 8, 100, 70, 5, view(0, 0), PROJECTION, MARGIN, sun, light, pixels, 10);
                        drawings++;
                    }
                }
                total += drawings;
                if (start % 18 == 0 && start <= 90) {
                    line.append(' ').append(start).append("°: ").append(drawings).append(',');
                }
            }
            System.out.println(line + " average of the day: " + total / 20.0);
        }
    }

    public static void main(String[] arguments) throws Exception {
        check(!keeps(new ShadowSchedule(), 0), "nothing was drawn");
        check(keeps(drawn(0, 0, 45), 9.9), "without a change the map stays for the longest wait");
        check(!keeps(drawn(0, 0, 45), 10.1), "and not longer");
        check(keeps(drawn(0, 0, 45), 0.1, OWNER, 32, 103.9, 0, 24, 45), "small changes are fine");
        check(!keeps(drawn(0, 0, 45), 0.1, OWNER, 32, 104.1, 0, 0, 45), "moved");
        check(!keeps(drawn(0, 0, 45), 0.1, OWNER, 32, 100, 0, 40, 45), "turned");
        check(!keeps(drawn(0, 0, 45), 0.1, OWNER, 32, 100, 0, 0, 45.5f), "sun moved");
        check(keeps(drawn(0, 0, 359.9f), 0.1, OWNER, 32, 100, 0, 0, 0.1f), "sun angle wraps around");
        check(!keeps(drawn(0, 0, 45), 0.1, OWNER, 31, 100, 0, 0, 45), "distance changed");
        check(!keeps(drawn(0, 0, 45), 0.1, new Object(), 32, 100, 0, 0, 45), "other textures");
        checkCoverage();

        // The camera is in section 6, 4, 0.
        ShadowSchedule near = drawn(0, 0, 45);
        near.changed((long) (0.01 * SECOND), 6, 4, 0, 0.1, 1.4, 10);
        check(keeps(near, 0.1) && !keeps(near, 0.12), "a change in the chunk of the player waits 0.1 seconds");
        ShadowSchedule neighbour = drawn(0, 0, 45);
        neighbour.changed(0, 7, 4, 0, 0.1, 1.4, 10);
        check(keeps(neighbour, 0.13) && !keeps(neighbour, 0.15), "one chunk away waits 1.4 times as long");
        check(ShadowSchedule.wait(33, 2, 3, 10) == 10_000_000_000L, "never longer than the longest wait");
        check(ShadowSchedule.wait(8, 0, 1.4, 10) == 0, "zero stays zero");
        ShadowSchedule middle = drawn(0, 0, 45);
        middle.changed((long) (0.1 * SECOND), 10, 4, 0, 0.1, 1.4, 10);
        check(keeps(middle, 0.47) && !keeps(middle, 0.5), "a change 4 chunks away waits 0.38 seconds");
        ShadowSchedule outside = drawn(0, 0, 45);
        outside.changed(0, 20, 4, 0, 0.1, 1.4, 10);
        check(keeps(outside, 0.6), "a change outside of the map does not matter");
        ShadowSchedule many = drawn(0, 0, 45);
        for (int i = 0; i < 100; i++) {
            many.changed((long) (i * 0.001 * SECOND), 10, 4, 0, 0.1, 1.4, 10);
        }
        check(!keeps(many, 0.5), "more changes do not postpone the first one");

        Vector3d before = new Vector3d(1_000_000.3, 70.1, -2_000_000.7);
        Vector3d after = new Vector3d(before).add(2.25, -0.5, 3.125);
        Vector3d block = new Vector3d(1_000_050, 64, -2_000_020);
        Matrix4f shadow = new Matrix4f().translate(0, 0, -100).rotateX(1.1f).rotateZ(0.7f).rotateY(-0.4f);
        ShadowSchedule far = new ShadowSchedule();
        far.drawn(0, OWNER, 8, 8, before.x, before.y, before.z, view(0, 0), PROJECTION, MARGIN, 45, shadow, 1, 10);
        Matrix4f moved = new Matrix4f();
        far.matrixFor(after.x, after.y, after.z, moved);
        Vector3f expected = shadow.transformPosition(new Vector3d(block).sub(before).get(new Vector3f()));
        Vector3f actual = moved.transformPosition(new Vector3d(block).sub(after).get(new Vector3f()));
        check(expected.distance(actual) < 1e-3, "position in the map: " + expected.distance(actual));

        Path file = Files.createTempDirectory("shadowpause").resolve("config/shadow-pause.properties");
        Settings settings = new Settings(file);
        settings.refresh(0);
        check(settings.start == 10 && settings.factor == 300 && Files.exists(file), "default file");
        Files.writeString(file, "frames=3\nblocks=2\n");
        Files.setLastModifiedTime(file, FileTime.fromMillis(1));
        settings.refresh(1);
        check(settings.blocks == 10, "not read again at once");
        settings.refresh(2_000_000_000L);
        check(settings.blocks == 2 && settings.enabled, "file of version 0.1.0");
        check(Files.readString(file).contains("seconds_at_chunk_0=0.10"), "file is brought up to date");
        check(Files.readString(file).contains("entity_blocks=32") && !settings.drawEntitiesTwice, "new settings");
        Files.writeString(file, "seconds_at_chunk_0=abc\nblocks=9\n");
        Files.setLastModifiedTime(file, FileTime.fromMillis(2));
        settings.refresh(4_000_000_000L);
        check(settings.blocks == 2, "bad values keep the old ones");
        Files.writeString(file, "seconds_at_64_chunks=20\nblocks=10\nentity_blocks=32\n");
        Files.setLastModifiedTime(file, FileTime.fromMillis(3));
        settings.refresh(6_000_000_000L);
        check(settings.start == 20 && settings.blocks == 10, "file of version 0.3.0");
        Files.writeString(file, "seconds_at_32_chunks=5\nlongest_wait_seconds=7\nsun_pixels=2\nblocks=10\n");
        Files.setLastModifiedTime(file, FileTime.fromMillis(4));
        settings.refresh(8_000_000_000L);
        check(settings.start == 10 && settings.longestWait == 7 && settings.sunPixels == 2, "file of version 0.4.0");
        Files.writeString(file, "seconds_at_chunk_0=0.33\nmultiplier_per_chunk=1.5\n");
        Files.setLastModifiedTime(file, FileTime.fromMillis(5));
        settings.refresh(10_000_000_000L);
        check(settings.start == 35 && settings.factor == 150, "decimals, in steps of the menu");

        checkSun();
        checkEntities();
        simulateDay();
        System.out.println(checks + " checks passed");
    }
}
