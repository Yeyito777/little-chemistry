#!/usr/bin/env python3
"""Draws the 16x16 tile behind the Little Chemistry advancement tab: deep space with a few stars.

Usage: python3 tools/space_background.py OUTPUT.png
"""
import random
import sys

from PIL import Image

random.seed(1000000)
image = Image.new("RGBA", (16, 16))
for y in range(16):
    for x in range(16):
        shade = random.randint(0, 6)
        image.putpixel((x, y), (8 + shade, 9 + shade, 22 + shade * 2, 255))
for x, y, level in [(2, 3, 235), (11, 1, 170), (7, 9, 205), (14, 12, 150), (4, 13, 120), (12, 7, 110), (0, 8, 90)]:
    image.putpixel((x, y), (level, level, min(255, level + 15), 255))
image.save(sys.argv[1])
