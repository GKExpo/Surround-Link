from pathlib import Path
from PIL import Image, ImageDraw

out = Path(__file__).resolve().parents[1] / "build/SurroundLink.ico"
im = Image.new("RGBA", (256, 256))
d = ImageDraw.Draw(im)
d.rounded_rectangle((8, 8, 248, 248), radius=56, fill="#171A20", outline="#30383F", width=4)
for x, h, color in [
    (56, 28, "#56BFA2"),
    (84, 58, "#7BD8BF"),
    (112, 38, "#56BFA2"),
    (144, 68, "#7BD8BF"),
    (172, 46, "#56BFA2"),
    (200, 24, "#7BD8BF"),
]:
    d.rounded_rectangle((x - 7, 128 - h, x + 7, 128 + h), radius=7, fill=color)
im.save(out, sizes=[(s, s) for s in (16, 24, 32, 48, 64, 128, 256)])
