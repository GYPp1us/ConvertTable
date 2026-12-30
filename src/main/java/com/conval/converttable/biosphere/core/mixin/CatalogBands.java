package com.conval.converttable.biosphere.core.mixin;

import com.conval.converttable.biosphere.engine.ClimateCatalog;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ClimateCatalog.class, remap = false)
public interface CatalogBands {
  @Accessor("families")
  Map<String, ClimateCatalog.Family> climates();
}
