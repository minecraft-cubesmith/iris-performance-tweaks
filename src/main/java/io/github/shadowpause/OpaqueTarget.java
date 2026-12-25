package io.github.shadowpause;

import net.irisshaders.iris.targets.RenderFramebuffer;

/** Added to the shadow textures of Iris. */
public interface OpaqueTarget {
    /** A framebuffer whose depth is the map without translucent blocks. */
    RenderFramebuffer shadowpause$opaqueTarget();
}
