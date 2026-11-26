#!/usr/bin/env python3
"""
Draws BusyCall's outer-display (Kyocera cover) call icon: a black handset on transparent,
96x96, the size the guide found draws best (docs/platform.md "Outer display").
Usage: python3 -I generate.py ../../app/src/main/res/drawable-nodpi/bc_cover_call.png
"""
import sys
from PIL import Image, ImageDraw

S = 4  # draw large, then shrink for smooth edges
W = 96 * S
img = Image.new("RGBA", (W, W), (0, 0, 0, 0))
d = ImageDraw.Draw(img)
black = (0, 0, 0, 255)
# The handle: a thick arc bowing toward the bottom left, from the earpiece (top left) to the
# mouthpiece (bottom right), like the usual phone symbol.
# A circle centred at (88, 8) passes through both pad centres, (23, 23) and (73, 73).
d.arc([21 * S, -59 * S, 155 * S, 75 * S], start=95, end=175, fill=black, width=17 * S)
# Earpiece and mouthpiece: rounded pads at each end of the handle.
d.rounded_rectangle([6 * S, 8 * S, 40 * S, 38 * S], radius=9 * S, fill=black)
d.rounded_rectangle([58 * S, 56 * S, 88 * S, 90 * S], radius=9 * S, fill=black)
img = img.resize((96, 96), Image.LANCZOS)
img.save(sys.argv[1])
