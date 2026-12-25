package com.llamalad7.mixinextras.injector.wrapoperation;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) public @interface WrapOperation { String[] method(); org.spongepowered.asm.mixin.injection.At[] at(); }
