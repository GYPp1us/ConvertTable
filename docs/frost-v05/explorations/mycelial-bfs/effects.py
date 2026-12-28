"""The three rings own *permissions*, not unconditional edits to the game world."""
def propose(engine,ring,p,*,player_placed=False,protected=False,natural=True,corresponding=True):
    winner=engine.members(ring,p)
    if winner is None or not engine.world.loaded((p[0]//16,p[1]//16,p[2]//16)) or engine.world.wall(p):
        return None
    if ring==0:return ('final-biome-id',winner)
    if player_placed or protected or not natural:return None
    # A physically later layer never steals another core's outer cell claim.
    if any(engine.members(i,p)!=winner for i in range(ring)):return None
    if ring==1:return ('corresponding' if corresponding else 'black-ash',winner)
    return ('terrain-proposal',winner) # no feature writing in this exploration
