"""Publish the current approved models. First-pass art is archived separately."""
from export_refined_assets import main
from build_frost_art import main as frost_art

if __name__ == '__main__':
    main()
    frost_art()
