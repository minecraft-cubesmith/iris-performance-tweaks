package com.llamalad7.mixinextras.injector.v2;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) public @interface WrapWithCondition { String[] method(); org.spongepowered.asm.mixin.injection.At[] at(); }
