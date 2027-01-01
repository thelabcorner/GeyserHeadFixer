# Marketing artwork

Four Blockstage panels with zinc IDE-inspired chrome, large typography, character-head illustrations, deterministic motion and animated grayscale blue-noise dithering. These are marketing illustrations, not screenshots or evidence of live client rendering.

- `panels.mjs`: original composition and animation recipe; standard 8×8×8 Java player-head geometry and 9×9×9 outer layer, with the standard head UVs.
- `showcase.json`: ordered panels, accessibility text and exact source evidence.
- `webp/`: 1600-pixel-wide, six-second infinite animations (hero at 15 fps, others at 12 fps).
- `still/`: first-frame reduced-motion PNGs.
- `report.json`: strict export report; sample counts precede WebP's merging of identical frames.

## Character art

Steve is rendered from the classic Minecraft Java 1.16.5 default skin (`assets/minecraft/textures/entity/steve.png`), obtained from a local client. Herobrine is the white-eye interpretation of that same classic head. Notch uses the public Minecraft profile skin returned by the Mojang session server; its 64×32 legacy texture was expanded to 64×64 and its fully opaque unused hat area cleared, matching legacy skin handling. The source skin texture hash is [292009a4925b58f02c77dadc3ecef07ea4c7472f64e0fdc32ce5522489362680](https://textures.minecraft.net/texture/292009a4925b58f02c77dadc3ecef07ea4c7472f64e0fdc32ce5522489362680).

Minecraft names and character imagery belong to their respective owners. No affiliation or endorsement is implied. The original skins, client archives and private renderer are not distributed in this repository.

## Regenerate

With the Blockstage renderer and authorized local skin inputs, make a private directory with `player.png` and `heads/steve.png`, `heads/herobrine.png`, `heads/notch.png` (64×64 PNGs). Then execute from the renderer checkout:

```sh
node bin/blockstage.mjs build /path/to/GeyserHeadFixer/docs/marketing/showcase.json --source /path/to/GeyserHeadFixer --skins /path/to/private-skins --strict --jobs 2 --out dist/geyserheadfixer
```

Copy only generated WebPs, stills and the report to this directory. Keep the project's technical README below the images.

## Validation

Strict evidence and asset-budget validation passed. All four WebPs decode to six-second infinitely repeating animations; all seam checks reported zero difference. The picture markup was tested using Chromium at 375, 768 and 1024 pixels, both light and dark themes, normal and reduced motion. Source selection, image decode and horizontal overflow were checked. Real-client Minecraft rendering is not established by this artwork.
