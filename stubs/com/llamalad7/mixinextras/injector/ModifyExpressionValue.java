package com.llamalad7.mixinextras.injector;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME) public @interface ModifyExpressionValue { String[] method(); org.spongepowered.asm.mixin.injection.At[] at(); }
