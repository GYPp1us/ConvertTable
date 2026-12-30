package com.conval.converttable.biosphere.core.mixin;

import com.conval.converttable.biosphere.engine.*;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The engine exposes guard registration but no read-only query for vanilla inventory admission. */
@Mixin(value = EngineModule.class, remap = false)
public interface EngineGuards {
  @Accessor("GUARDS")
  static List<BiosphereApi.Permission> all() {
    throw new AssertionError();
  }
}
