package com.conval.converttable.biosphere.engine;

import com.conval.converttable.biosphere.registry.*;

public final class EngineFactory implements FrostContent {
  @Override
  public void contribute(Factories f) {
    f.block(KeyCatalog.ORIGO_BJORDA, CoreBlock::new);
  }
}
