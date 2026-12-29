package com.conval.converttable.biosphere.altar;

import com.conval.converttable.biosphere.escort.EscortSpirit;
import com.conval.converttable.biosphere.escort.SnowWand;
import com.conval.converttable.biosphere.registry.*;

public final class AltarContent implements FrostContent {
    @Override
    public void contribute(Factories f) {
        f.block(KeyCatalog.LIMEN_BUVEGA, AltarBlock::new);
        f.tool(KeyCatalog.QUAESTIO_KYTIAI, SnowWand::new);
        f.spirit(EscortSpirit::new);
    }
}
