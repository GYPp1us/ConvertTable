/**
 * Server-authoritative snowline ecology. The external entry is {@link BiosphereApi}; item
 * identities and block factories stay in the registry module. No client class, player-supplied
 * balance, forced chunk load or direct native world generation against a live chunk belongs here.
 *
 * <p>Three independent permissions: a reachable cell may receive a real final biome; middle-band
 * material edits additionally need trustworthy provenance and a safe unchanged neighborhood;
 * production needs the inner wave, a complete six-face enclosure, a unique bed column and a payable
 * server ledger. A newly discovered hole suspends production, not player construction.
 *
 * <p>A candidate that might lose a contested cell is checked against the other wave's actual
 * pending sites within its authorized range, not against an imaginary unlocked sphere. Each path
 * must cross that real frontier before it could reach the cell. A cold or uncertain proof stays
 * conservative. Escrow also remembers four physical payout ordinals, so a hopper cannot make an old
 * ledger backup mint a second slate.
 */
package com.conval.converttable.biosphere.engine;
