package io.github.shadowpause;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.irisshaders.iris.shadows.ShadowRenderTargets;

/**
 * Copies of the two depth textures of Iris, without entities. The data never leaves the
 * graphics card.
 *
 * <p>The methods of the game are looked up by name once. That works no matter whether their
 * owner is a class or an interface. Constant handles are as fast as direct calls.
 */
public final class SavedMaps {
    private static final MethodHandle ENCODER;
    private static final MethodHandle COPY;
    private static final MethodHandle CREATE;
    private static final MethodHandle USAGE;
    private static final MethodHandle FORMAT;

    static {
        MethodHandle newEncoder = null;
        MethodHandle copy = null;
        MethodHandle create = null;
        MethodHandle usage = null;
        MethodHandle format = null;
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> device = RenderSystem.class.getMethod("getDevice").getReturnType();
            Class<?> encoder = device.getMethod("createCommandEncoder").getReturnType();
            MethodHandle getDevice = lookup.findStatic(RenderSystem.class, "getDevice", MethodType.methodType(device));
            newEncoder = MethodHandles.filterReturnValue(getDevice,
                    lookup.findVirtual(device, "createCommandEncoder", MethodType.methodType(encoder)))
                .asType(MethodType.methodType(Object.class));
            copy = lookup.findVirtual(encoder, "copyTextureToTexture",
                    MethodType.methodType(void.class, GpuTexture.class, GpuTexture.class, int.class, int.class, int.class,
                        int.class, int.class, int.class, int.class))
                .asType(MethodType.methodType(void.class, Object.class, GpuTexture.class, GpuTexture.class, int.class,
                    int.class, int.class, int.class, int.class, int.class, int.class));
            create = MethodHandles.foldArguments(
                lookup.findVirtual(device, "createTexture",
                    MethodType.methodType(GpuTexture.class, String.class, int.class, GpuFormat.class, int.class, int.class,
                        int.class, int.class)), getDevice);
            usage = lookup.findVirtual(GpuTexture.class, "usage", MethodType.methodType(int.class));
            format = lookup.findVirtual(GpuTexture.class, "getFormat", MethodType.methodType(GpuFormat.class));
        } catch (ReflectiveOperationException exception) {
            System.out.println("[Shadow Pause] Switched off, this version of the game is not supported: " + exception);
        }
        ENCODER = newEncoder;
        COPY = copy;
        CREATE = create;
        USAGE = usage;
        FORMAT = format;
    }

    private ShadowRenderTargets targets;
    private GpuTexture opaque;
    private GpuTexture all;
    private int size;

    /** Whether the game has all methods that are needed. The last one found is this. */
    public static boolean isSupported() {
        return FORMAT != null;
    }

    /**
     * Creates the copies for these textures, if that has not happened yet.
     *
     * @param both whether the map with translucent blocks needs a copy too
     */
    public void prepare(ShadowRenderTargets targets, boolean both) {
        if (targets != this.targets) {
            release();
            size = targets.getResolution();
            opaque = create("Shadow Pause / Opaque", targets.getDepthTexture());
            this.targets = targets;
        }
        if (both && all == null) {
            all = create("Shadow Pause / All", targets.getDepthTexture());
        } else if (!both && all != null) {
            close(all);
            all = null;
        }
    }

    public boolean belongsTo(ShadowRenderTargets targets) {
        return targets == this.targets;
    }

    public void release() {
        targets = null;
        close(opaque);
        close(all);
        opaque = null;
        all = null;
    }

    public void saveOpaque() {
        copy(targets.getDepthTexture(), opaque);
    }

    public void saveAll() {
        copy(targets.getDepthTexture(), all);
    }

    public void restoreOpaque() {
        copy(opaque, targets.getDepthTexture());
    }

    /** Puts the saved map where shaders look for the one without translucent blocks. */
    public void restoreOpaqueInPlace() {
        copy(opaque, targets.getDepthTextureNoTranslucents());
    }

    public void restoreAll() {
        copy(all, targets.getDepthTexture());
    }

    private void copy(GpuTexture from, GpuTexture to) {
        try {
            COPY.invokeExact((Object) ENCODER.invokeExact(), from, to, 0, 0, 0, 0, 0, size, size);
        } catch (Throwable throwable) {
            throw new IllegalStateException("cannot copy the shadow map", throwable);
        }
    }

    private GpuTexture create(String name, GpuTexture model) {
        try {
            return (GpuTexture) CREATE.invoke(name, (int) USAGE.invoke(model), (GpuFormat) FORMAT.invoke(model), size, size,
                1, 1);
        } catch (Throwable throwable) {
            throw new IllegalStateException("cannot create a shadow map", throwable);
        }
    }

    private static void close(Object texture) {
        if (texture instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception exception) {
                throw new IllegalStateException("cannot delete a shadow map", exception);
            }
        }
    }
}
