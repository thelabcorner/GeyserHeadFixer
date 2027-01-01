# Marketing artwork

Four original Blockstage panels in a zinc IDE-inspired visual system. The textures and abbreviated hashes are illustrations, not screenshots, player skins, extracted game assets, or claims of real-client rendering. Each panel's source-backed claims are listed in `showcase.json`.

- `panels.mjs`: authored artwork, outlined type and periodic motion recipes.
- `showcase.json`: ordered panel manifest, accessibility text and exact evidence markers.
- `webp/`: animated GitHub README assets; six-second infinite loops, 1600 px width.
- `still/`: first-frame PNG alternatives for reduced motion.
- `report.json`: strict Blockstage export report (sample counts precede WebP's merging of identical frames).

## Regenerate

With access to the author's Blockstage renderer, run from that renderer's checkout:

```sh
node bin/blockstage.mjs build /path/to/GeyserHeadFixer/docs/marketing/showcase.json --source /path/to/GeyserHeadFixer --strict --jobs 2 --out dist/geyserheadfixer
```

Copy only the generated WebPs, stills and report into this directory. The original project README documentation must remain intact below the artwork. Blockstage itself and its dependencies are not distributed here.

## Validation

Strict evidence checks and asset budgets passed. All four animations decode to six-second looping WebPs; reduced-motion PNGs match their first rendered states. Blockstage reports zero loop seam difference for all four. The actual README picture markup was exercised in headless Chromium at 375, 768 and 1024 px widths with light/dark and reduced/normal motion preferences (12 combinations). Images loaded without horizontal overflow and the proper static or animated source was selected. Real-client Minecraft rendering is outside the scope of this artwork.
